package org.fogofwarlabs.sc4j.engine.app.control;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.log.LogLevel;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.engine.session.SimulationAdvance;
import org.fogofwarlabs.sc4j.engine.session.SimulationControl;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * Runs the operations of requests and script code over the frames of the client. An operation must not start while script code runs: script code
 * only adds operations ({@link #add}), and {@link #run} starts them. An answer can cause script code to add further operations.
 */
final class ControlOperations {
    private static final @NotNull Logger LOGGER = Logger.of(ControlOperations.class);

    /**
     * The maximum number of operations that one call of {@link #run} starts.
     */
    private static final int MAXIMUM_STARTS = 1_000;

    private final @NotNull SimulationControl simulation;

    private final @NotNull List<@NotNull ControlOperation> pending;
    private final @NotNull List<@NotNull ControlOperation> running;

    private boolean answered;

    /**
     * Creates a {@link ControlOperations} instance without operations.
     *
     * @param simulation the simulation control of the client
     */
    ControlOperations(@NotNull SimulationControl simulation) {
        this.simulation = simulation;

        this.pending = new ArrayList<>();
        this.running = new ArrayList<>();

        this.answered = false;
    }

    /**
     * @return {@code true} if an operation is pending, runs or was answered since the start of the last frame, {@code false} otherwise
     */
    boolean isBusy() {
        return this.answered || !this.pending.isEmpty() || !this.running.isEmpty();
    }

    /**
     * @return {@code true} if a running operation requires a drawn frame, {@code false} otherwise
     */
    boolean isDrawRequired() {
        for (ControlOperation operation : this.running) {
            if (operation.isDrawRequired()) {
                return true;
            }
        }

        return false;
    }


    /**
     * Adds an operation, which starts with the next {@link #run}.
     *
     * @param operation the operation
     */
    void add(@NotNull ControlOperation operation) {
        this.pending.add(operation);
    }

    /**
     * Adds an operation and starts all pending operations that are ready ({@link #run}).
     *
     * @param operation the operation
     */
    void start(@NotNull ControlOperation operation) {
        this.add(operation);
        this.run();
    }

    /**
     * Begins a frame: cancels the pending operations and aborts the running operations whose connection closed.
     */
    void beginFrame() {
        this.answered = false;

        for (ControlOperation operation : List.copyOf(this.pending)) {
            if (!operation.getReply().isConnected()) {
                this.pending.remove(operation);
                operation.cancel();
            }
        }

        for (ControlOperation operation : this.running) {
            if (!operation.getReply().isConnected()) {
                operation.abort();
            }
        }
    }

    /**
     * Starts the pending operations that are ready in the order they were added, including those added during the call, at most
     * {@value #MAXIMUM_STARTS}. An operation that can advance the game ({@link ControlOperation#isAdvancing}) is not ready while a stopped advance
     * is not done yet; it stays pending. The start of a cancelling operation ({@link ControlOperation#isCancelling}) first cancels the pending
     * operations that were added before it.
     */
    void run() {
        for (int count = 0; count < MAXIMUM_STARTS; count++) {
            int index = this.findReadyIndex();

            if (index < 0) {
                return;
            }

            ControlOperation operation = this.pending.remove(index);

            if (operation.isCancelling()) {
                this.cancelPending(index);
            }

            this.running.add(operation);
            this.startReady(operation);
            this.removeDone(operation);
        }
    }

    /**
     * Starts the pending operations that are ready, stops the running advance, if there is one, and cancels all operations that are still pending.
     */
    void cancelAdvance() {
        this.run();

        SimulationAdvance current = this.simulation.findAdvance();

        if (current != null && current.findStop() == null) {
            this.simulation.hold();
        }

        this.cancelPending(this.pending.size());
    }

    /**
     * Continues the running operations at the end of a frame.
     *
     * @param drawn {@code true} if the frame was drawn, {@code false} otherwise
     */
    void endFrame(boolean drawn) {
        for (ControlOperation operation : List.copyOf(this.running)) {
            operation.endFrame(drawn);

            this.removeDone(operation);
        }
    }

    /**
     * Answers every operation with an error.
     *
     * @param message the message
     */
    void failAll(@NotNull String message) {
        List<ControlOperation> failed = new ArrayList<>(this.running);

        failed.addAll(this.pending);

        this.running.clear();
        this.pending.clear();

        for (ControlOperation operation : failed) {
            operation.fail(message);
        }
    }

    /**
     * Finds the index of the first pending operation that is ready, or returns {@code -1} if there is none.
     */
    private int findReadyIndex() {
        SimulationAdvance advance = this.simulation.findAdvance();
        boolean advanceStopped = advance != null && advance.findStop() != null;

        for (int index = 0; index < this.pending.size(); index++) {
            if (!advanceStopped || !this.pending.get(index).isAdvancing()) {
                return index;
            }
        }

        return -1;
    }

    /**
     * Starts an operation. An exception of the start, for example of a scene that handles an injected input event, is logged and answered as an
     * error.
     */
    private void startReady(@NotNull ControlOperation operation) {
        try {
            operation.start();
        } catch (RuntimeException exception) {
            LOGGER.exception(LogLevel.ERROR, exception, "CONTROL: an operation failed");

            operation.abort();
            operation.fail(Exceptions.format("The operation failed: {0}", exception));
        }
    }

    /**
     * Cancels the first pending operations.
     *
     * @param count the number of operations
     */
    private void cancelPending(int count) {
        List<ControlOperation> first = this.pending.subList(0, count);
        List<ControlOperation> cancelled = List.copyOf(first);

        first.clear();

        for (ControlOperation operation : cancelled) {
            this.answered = true;

            operation.cancel();
        }
    }

    private void removeDone(@NotNull ControlOperation operation) {
        if (operation.isDone()) {
            this.running.remove(operation);
            this.answered = true;
        }
    }
}
