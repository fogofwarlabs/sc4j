package org.fogofwarlabs.sc4j.engine.script.inspector;

import org.fogofwarlabs.sc4j.engine.script.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Holds the requests of a {@link ScriptInspector} whose promise is pending ({@code awaitPromise}). For each request a state object in the
 * machine records whether the promise is settled, and its value or error. The host's thread reads the state objects between the machine calls
 * ({@link #answerSettled}). A request has no time limit. It is answered with an error if the promise is garbage-collected before it settles, if the
 * host reports that a call was stopped ({@link #markStopped}), if the target is detached or if the state of the machine is reset. If the
 * connection closes, its requests are removed without an answer.
 */
final class InspectorPromises {
    /**
     * The function that is called on a promise, adds its handlers to the promise and returns the state object that the handlers update.
     */
    static final @NotNull String WATCH_FUNCTION = """
                                                  function () {
                                                      const state = {settled: false, failed: false, value: undefined, promise: new WeakRef(this)};
                                                      const settle = (failed, value) => {
                                                          state.settled = true;
                                                          state.failed = failed;
                                                          state.value = value;
                                                      };
                                                      this.then(value => settle(false, value), error => settle(true, error));
                                                      return state;
                                                  }
                                                  """;
    /**
     * The function that returns the value of the settled state object it is called on, or throws it if the promise was rejected.
     */
    static final @NotNull String UNWRAP_FUNCTION = """
                                                   function () {
                                                       if (this.failed) {
                                                           throw this.value;
                                                       }
                                                       return this.value;
                                                   }
                                                   """;

    /**
     * The function that is called on a state object and returns whether its promise is settled: {@code true} or {@code false}, or {@code null}
     * if the promise was garbage-collected.
     */
    private static final @NotNull String IS_SETTLED_FUNCTION = """
                                                               function () {
                                                                   if (this.settled) {
                                                                       return true;
                                                                   }
                                                                   return this.promise.deref() === undefined ? null : false;
                                                               }
                                                               """;

    private static final @NotNull String COLLECTED_MESSAGE = "The promise was garbage-collected before it settled.";
    private static final @NotNull String RESET_MESSAGE = "The script machine was reset.";

    /**
     * Represents a request whose promise is pending.
     */
    private static final class PendingRequest {
        private final @NotNull ScriptInspectorRequest request;
        private final @NotNull InspectorObjects.Origin origin;
        private final @NotNull ScriptDebugValue state;

        /**
         * The error message for the answer if the promise is not settled, or {@code null} if no call was stopped.
         */
        private @Nullable String stopMessage;

        private PendingRequest(@NotNull ScriptInspectorRequest request, @NotNull InspectorObjects.Origin origin, @NotNull ScriptDebugValue state) {
            this.request = request;
            this.origin  = origin;
            this.state   = state;

            this.stopMessage = null;
        }
    }


    private final @NotNull ScriptInspector inspector;

    private final @NotNull List<@NotNull PendingRequest> pendingRequests;

    /**
     * The usage object of the last machine call before the last complete {@link #answerSettled}. The same object means that no call ran since.
     */
    private @Nullable ScriptCallUsage seenUsage;

    /**
     * Creates an {@link InspectorPromises} instance without requests.
     *
     * @param inspector the inspector of the requests
     */
    InspectorPromises(@NotNull ScriptInspector inspector) {
        this.inspector = inspector;

        this.pendingRequests = new ArrayList<>();

        this.seenUsage = null;
    }

    private synchronized @NotNull List<@NotNull PendingRequest> copyPendingRequests() {
        return List.copyOf(this.pendingRequests);
    }


    /**
     * Adds a request whose promise is pending.
     *
     * @param request the request
     * @param origin  the group and execution context of the result
     * @param state   the state object of {@link #WATCH_FUNCTION}
     */
    synchronized void add(@NotNull ScriptInspectorRequest request, @NotNull InspectorObjects.Origin origin, @NotNull ScriptDebugValue state) {
        this.pendingRequests.add(new PendingRequest(request, origin, state));
    }

    private synchronized boolean remove(@NotNull PendingRequest pending) {
        return this.pendingRequests.remove(pending);
    }

    /**
     * Marks the requests that the next {@link #answerSettled} answers with an error, unless their promises are settled.
     *
     * @param message the message of the error
     */
    void markStopped(@NotNull String message) {
        for (PendingRequest pending : this.copyPendingRequests()) {
            pending.stopMessage = message;
        }
    }

    /**
     * Answers the requests whose promises are settled. Runs on the host's thread between the machine calls. Does nothing if the machine ran no
     * call since the last invocation.
     *
     * @param target the attached target
     */
    void answerSettled(@NotNull InspectedTarget target) {
        ScriptDebugger debugger = target.getDebugger();
        ScriptMachine machine = debugger.getMachine();
        List<PendingRequest> open = this.copyPendingRequests();

        if (open.isEmpty() || machine.getLastCallUsage() == this.seenUsage) {
            return;
        }

        for (PendingRequest pending : open) {
            ScriptInspectorContext context = pending.origin.getContext().getContext();

            try {
                ScriptDebugResult result = context.run(debugger, true, scope -> debugger.callFunction(IS_SETTLED_FUNCTION, pending.state));
                Object settled = Objects.requireNonNull(result).getValue().findPrimitive();
                String stopMessage = pending.stopMessage;

                if (Boolean.TRUE.equals(settled)) {
                    if (this.remove(pending)) {
                        pending.request.getSession().getEvaluator().answerSettled(pending.request, target, pending.origin, pending.state);
                    }
                } else if (stopMessage != null) {
                    this.end(debugger, pending, stopMessage);
                } else if (settled == null) {
                    this.end(debugger, pending, COLLECTED_MESSAGE);
                }
            } catch (ScriptBudgetException exception) {
                // The call also ran a pending job, which exceeded the budget. The next invocation reads the state objects again.
                this.inspector.sendException(target.getTarget(), String.valueOf(exception.getMessage()), exception.findScriptStack());

                return;
            } catch (IllegalArgumentException exception) {
                this.fail(pending, RESET_MESSAGE);
            } catch (ScriptException | IllegalStateException exception) {
                this.end(debugger, pending, String.valueOf(exception.getMessage()));
            }
        }

        this.seenUsage = machine.getLastCallUsage();
    }

    /**
     * Answers a request with an error and releases its state object, unless the machine is closed.
     */
    private void end(@NotNull ScriptDebugger debugger, @NotNull PendingRequest pending, @NotNull String message) {
        this.fail(pending, message);

        try {
            debugger.release(pending.state);
        } catch (IllegalStateException exception) {
            // The machine is closed.
        }
    }

    private void fail(@NotNull PendingRequest pending, @NotNull String message) {
        if (this.remove(pending)) {
            pending.request.fail(message);
        }
    }

    /**
     * Answers all requests with an error.
     *
     * @param message the message of the error
     */
    void failAll(@NotNull String message) {
        for (PendingRequest pending : this.copyPendingRequests()) {
            this.fail(pending, message);
        }
    }

    /**
     * Removes the requests of a closed session without an answer and releases their state objects, on the host's thread between the calls of
     * the machine or within a pause.
     *
     * @param target  the attached target
     * @param session the session
     */
    void drop(@NotNull InspectedTarget target, @NotNull InspectorSession session) {
        for (PendingRequest pending : this.copyPendingRequests()) {
            if (pending.request.getSession() == session && this.remove(pending)) {
                target.getDebugger().release(pending.state);
            }
        }
    }
}
