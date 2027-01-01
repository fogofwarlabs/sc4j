package org.fogofwarlabs.sc4j.engine.script.inspector;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.json.JsonReader;
import org.fogofwarlabs.sc4j.base.work.ThreadSpec;
import org.fogofwarlabs.sc4j.base.work.WorkScope;
import org.fogofwarlabs.sc4j.engine.script.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;

/**
 * Serves one DevTools connection: reads its Chrome DevTools Protocol requests, answers them, and sends it the events of the inspector.
 * <p>
 * Of the {@code Runtime} domain the session answers {@code enable}, {@code disable}, {@code compileScript} and {@code getIsolateId} at once.
 * {@code evaluate}, {@code callFunctionOn}, {@code getProperties}, {@code releaseObject} and {@code releaseObjectGroup} run on the host's
 * thread between the calls of the machine or within a pause of the debugger ({@link InspectorEvaluator}).
 * <p>
 * Of the {@code Debugger} domain ({@link InspectorDebugger}) it answers {@code enable}, which sends a {@code Debugger.scriptParsed} event for
 * each script file of the target, {@code disable}, {@code getScriptSource}, {@code setBreakpointByUrl}, {@code removeBreakpoint},
 * {@code setBreakpointsActive}, {@code setPauseOnExceptions}, {@code pause}, {@code resume}, {@code stepOver}, {@code stepInto} and
 * {@code stepOut} at once, and {@code evaluateOnCallFrame} within the pause. {@code getPossibleBreakpoints} is answered with an empty list.
 * <p>
 * The methods of an added domain ({@link ScriptInspectorDomain}) are handled by the domain, except {@code enable} and {@code disable}, which
 * the session answers. Any other method is answered with the error for an unknown method ({@link ScriptInspectorRequest#failUnknownMethod}).
 * <p>
 * A request to the script machine that is queued for longer than the timeout, while the host runs no requests and the debugger does not pause,
 * is answered with an error.
 * <p>
 * A task of the server's blocking lane reads the connection and a dedicated platform thread writes it; the host's thread or the pause runs the
 * tasks. When the inspector stops, the session answers its open requests with an error and sends the queued messages, then the close frame.
 */
final class InspectorSession {
    /**
     * The largest length of a request in bytes.
     */
    static final int MAXIMUM_MESSAGE_LENGTH = 16 * 1024 * 1024;

    private static final long WRITER_POLL_MILLIS = 250;
    private static final @NotNull String WRITER_THREAD_NAME = "devtools-writer";

    private static final @NotNull String ENABLE_METHOD = "enable";
    private static final @NotNull String DISABLE_METHOD = "disable";

    private static final @NotNull String NO_TARGET_MESSAGE = "No script machine is attached.";
    private static final @NotNull String NO_RUN_MESSAGE = "The host ran no requests: it is paused or has ended.";
    private static final @NotNull String STOPPED_MESSAGE = "The inspector stopped.";
    private static final @NotNull String NO_SCRIPT_MESSAGE = "No script for id: {0}";

    private static final @NotNull String BACKTRACE_GROUP = "backtrace";
    private static final @NotNull Map<String, ScriptDebugger.ExceptionPause> EXCEPTION_PAUSES = Map.of(
            "none", ScriptDebugger.ExceptionPause.NONE, "uncaught", ScriptDebugger.ExceptionPause.UNCAUGHT,
            "caught", ScriptDebugger.ExceptionPause.ALL, "all", ScriptDebugger.ExceptionPause.ALL
    );

    /**
     * Returns a JSON object as a map.
     *
     * @param value the JSON value
     * @return the object, or an empty map if the value is no object
     */
    @SuppressWarnings("unchecked")
    static @NotNull Map<String, Object> toObject(@Nullable Object value) {
        return value instanceof Map<?, ?> map ? (Map<String, Object>) map : Map.of();
    }


    private final @NotNull ScriptInspector inspector;

    private final @NotNull Socket socket;
    private final @NotNull WebSocketConnection connection;

    private final @NotNull String targetId;
    private final @NotNull WorkScope work;

    private final @NotNull InspectorOutput output;
    private final @NotNull Set<@NotNull ScriptInspectorRequest> openRequests;
    private final @NotNull Queue<@NotNull InspectorScriptTask> pending;

    private final @NotNull InspectorObjects objects;
    private final @NotNull InspectorEvaluator evaluator;

    private volatile boolean runtimeEnabled;
    private volatile boolean debuggerEnabled;
    private final @NotNull Set<@NotNull String> enabledDomains;

    private volatile boolean finishing;
    private final @NotNull CountDownLatch written;
    private final @NotNull AtomicBoolean closed;

    /**
     * Creates an {@link InspectorSession} instance over a connection whose WebSocket handshake is done.
     *
     * @param inspector  the inspector
     * @param socket     the socket of the connection
     * @param connection the WebSocket connection over the socket
     * @param targetId   the id of the inspector's target
     * @param work       the work scope of the session's writer thread
     */
    InspectorSession(@NotNull ScriptInspector inspector, @NotNull Socket socket, @NotNull WebSocketConnection connection,
                     @NotNull String targetId, @NotNull WorkScope work) {
        this.inspector = inspector;

        this.socket     = socket;
        this.connection = connection;

        this.targetId = targetId;
        this.work     = work;

        this.output       = new InspectorOutput(inspector::createDroppedLinesMessage);
        this.openRequests = ConcurrentHashMap.newKeySet();
        this.pending      = new ConcurrentLinkedQueue<>();

        this.objects   = new InspectorObjects();
        this.evaluator = new InspectorEvaluator(inspector, this.objects);

        this.runtimeEnabled  = false;
        this.debuggerEnabled = false;
        this.enabledDomains  = ConcurrentHashMap.newKeySet();

        this.finishing = false;
        this.written   = new CountDownLatch(1);
        this.closed    = new AtomicBoolean(false);
    }

    /**
     * @return the evaluator of the session's requests to the script machine
     */
    @NotNull InspectorEvaluator getEvaluator() {
        return this.evaluator;
    }

    /**
     * @return {@code true} if the connection closed, {@code false} otherwise
     */
    boolean isClosed() {
        return this.closed.get();
    }

    /**
     * @return {@code true} if the session receives the {@code Runtime} events, {@code false} otherwise
     */
    boolean isRuntimeEnabled() {
        return this.runtimeEnabled;
    }

    /**
     * Sets whether the session receives the {@code Runtime} events.
     *
     * @param runtimeEnabled {@code true} after {@code Runtime.enable}
     */
    void setRuntimeEnabled(boolean runtimeEnabled) {
        this.runtimeEnabled = runtimeEnabled;
    }

    /**
     * @return {@code true} if the session receives the {@code Debugger} events, {@code false} otherwise
     */
    boolean isDebuggerEnabled() {
        return this.debuggerEnabled && !this.isClosed();
    }

    /**
     * Sets whether the session receives the {@code Debugger} events.
     *
     * @param debuggerEnabled {@code true} after {@code Debugger.enable}
     */
    void setDebuggerEnabled(boolean debuggerEnabled) {
        this.debuggerEnabled = debuggerEnabled;
    }

    /**
     * Checks whether the session receives the events of an added domain.
     *
     * @param domainName the name of the domain
     * @return {@code true} if the session has the domain enabled, {@code false} otherwise
     */
    boolean isDomainEnabled(@NotNull String domainName) {
        return this.enabledDomains.contains(domainName);
    }


    /**
     * Reads and answers the requests on the calling thread until the connection ends, then closes the session. Starts the writer thread in
     * the session's work scope.
     */
    void run() {
        try {
            this.work.startThread(ThreadSpec.named(WRITER_THREAD_NAME), this::writeMessages);
        } catch (IllegalStateException exception) {
            this.close();

            return;
        }

        try {
            for (String message = this.connection.readMessage(); message != null && !this.isClosed(); message = this.connection.readMessage()) {
                this.handleMessage(message);
            }
        } catch (IOException exception) {
            // The connection ended.
        } finally {
            this.close();
        }
    }

    /**
     * Writes the messages until the connection closes, or until the output has ended and is empty, then sends the close frame.
     */
    private void writeMessages() {
        try {
            while (!this.isClosed() && !this.output.isFinished()) {
                String message = this.output.poll(WRITER_POLL_MILLIS);

                if (message != null) {
                    this.connection.writeText(message);
                }

                this.expireTasks();
            }

            if (!this.isClosed()) {
                this.connection.close(WebSocketConnection.CLOSE_GOING_AWAY);
            }
        } catch (IOException exception) {
            this.close();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            this.close();
        } finally {
            this.written.countDown();
        }
    }

    /**
     * Answers with an error the tasks that are queued for longer than the timeout.
     */
    private void expireTasks() {
        long now = System.nanoTime();
        long timeout = this.inspector.getRequestTimeoutNanos();

        for (Iterator<InspectorScriptTask> iterator = this.pending.iterator(); iterator.hasNext(); ) {
            InspectorScriptTask task = iterator.next();

            if (task.isClaimed()) {
                iterator.remove();
            } else if (now - task.getCreatedNanos() > timeout && task.claim()) {
                iterator.remove();
                InspectorEvaluator.answerUnavailable(task.getRequest(), NO_RUN_MESSAGE);
            }
        }
    }

    private void handleMessage(@NotNull String text) {
        Map<String, Object> message;

        try {
            message = toObject(JsonReader.parse(text.getBytes(StandardCharsets.UTF_8)));
        } catch (IOException exception) {
            return;
        }

        if (!(message.get("id") instanceof Number id) || !(message.get("method") instanceof String method)) {
            return;
        }

        ScriptInspectorRequest request = new ScriptInspectorRequest(this, id.longValue(), method, toObject(message.get("params")));

        this.openRequests.add(request);

        if (this.finishing) {
            request.fail(STOPPED_MESSAGE);

            return;
        }

        ScriptInspectorDomain domain = this.inspector.findDomain(request.getDomainName());

        try {
            if (domain == null) {
                this.dispatch(request);
            } else {
                this.dispatch(request, domain);
            }
        } catch (RuntimeException exception) {
            request.fail(exception);
        }
    }

    /**
     * Enables or disables the events of an added domain for the session, or queues any other request of the domain for the host's thread.
     */
    private void dispatch(@NotNull ScriptInspectorRequest request, @NotNull ScriptInspectorDomain domain) {
        switch (request.getMethod()) {
            case ENABLE_METHOD -> {
                this.enabledDomains.add(domain.getName());
                request.reply(Map.of());
            }
            case DISABLE_METHOD -> {
                this.enabledDomains.remove(domain.getName());
                request.reply(Map.of());
            }
            default -> this.inspector.queue(domain, request);
        }
    }

    private void dispatch(@NotNull ScriptInspectorRequest request) {
        InspectorDebugger debugger = this.inspector.getDebugger();

        switch (request.getQualifiedMethod()) {
            case "Runtime.enable" -> {
                this.inspector.enableRuntime(this);
                request.reply(Map.of());
            }
            case "Runtime.disable" -> {
                this.runtimeEnabled = false;
                request.reply(Map.of());
            }
            case "Runtime.evaluate",
                 "Runtime.callFunctionOn",
                 "Runtime.getProperties",
                 "Runtime.releaseObject",
                 "Runtime.releaseObjectGroup",
                 "Debugger.evaluateOnCallFrame" -> this.queueTask(request);
            case "Runtime.compileScript" -> request.reply(this.evaluator.compileScript(request));
            case "Runtime.getIsolateId" -> request.reply(Map.of("id", this.targetId));
            case "Debugger.enable" -> {
                request.reply(Map.of("debuggerId", this.targetId));
                this.inspector.enableDebugger(this);
            }
            case "Debugger.disable" -> {
                this.debuggerEnabled = false;
                request.reply(Map.of());
                debugger.updateEnabled();
            }
            case "Debugger.getScriptSource" -> {
                String source = this.findScriptSource(request.getText("scriptId"));

                request.reply(Map.of("scriptSource", source));
            }
            case "Debugger.getPossibleBreakpoints" -> request.reply(Map.of("locations", List.of()));
            case "Debugger.setBreakpointByUrl" -> request.reply(this.setBreakpointByUrl(request));
            case "Debugger.removeBreakpoint" -> {
                debugger.removeBreakpoint(request.getText("breakpointId"));
                request.reply(Map.of());
            }
            case "Debugger.setBreakpointsActive" -> {
                debugger.setActive(request.getBoolean("active", false));
                request.reply(Map.of());
            }
            case "Debugger.setPauseOnExceptions" -> {
                debugger.setExceptionPause(EXCEPTION_PAUSES.getOrDefault(request.getText("state"), ScriptDebugger.ExceptionPause.NONE));
                request.reply(Map.of());
            }
            case "Debugger.pause" -> {
                debugger.requestPause();
                request.reply(Map.of());
            }
            case "Debugger.resume" -> {
                debugger.resume(InspectorDebugger.Step.NONE);
                request.reply(Map.of());
            }
            case "Debugger.stepOver" -> {
                debugger.resume(InspectorDebugger.Step.OVER);
                request.reply(Map.of());
            }
            case "Debugger.stepInto" -> {
                debugger.resume(InspectorDebugger.Step.INTO);
                request.reply(Map.of());
            }
            case "Debugger.stepOut" -> {
                debugger.resume(InspectorDebugger.Step.OUT);
                request.reply(Map.of());
            }
            default -> request.failUnknownMethod();
        }
    }

    private void queueTask(@NotNull ScriptInspectorRequest request) {
        if (this.inspector.findInspected() == null) {
            InspectorEvaluator.answerUnavailable(request, NO_TARGET_MESSAGE);

            return;
        }

        InspectorScriptTask task = new InspectorScriptTask(request, System.nanoTime());

        this.pending.add(task);
        this.inspector.queue(task);
    }

    /**
     * Adds a breakpoint by {@code url} or {@code urlRegex} at {@code lineNumber}, with an optional {@code condition}; its locations are the
     * first lines with code from that line on, in each script file of the attached target that it matches and whose code at that line is
     * in the machine ({@link InspectorDebugger#findLocations}).
     */
    private @NotNull Map<String, Object> setBreakpointByUrl(@NotNull ScriptInspectorRequest request) {
        String url = request.findText("url");
        String urlRegex = request.findText("urlRegex");

        if (url == null && urlRegex == null || !(request.getParameters().get("lineNumber") instanceof Number lineNumber)) {
            throw Exceptions.newIllegalArgumentException("Invalid parameters: url or urlRegex and lineNumber are missing.");
        }

        int line = lineNumber.intValue();
        String id = this.inspector.getDebugger().addBreakpoint(this, url, url == null ? Pattern.compile(urlRegex) : null, line + 1,
                                                               request.findText("condition"));
        InspectedTarget target = this.inspector.findInspected();
        List<Object> locations = new ArrayList<>();
        Map<String, Object> result = new LinkedHashMap<>();

        if (target != null) {
            for (ScriptBreakpoint location : this.inspector.getDebugger().findLocations(id)) {
                locations.add(Map.of("scriptId", target.getScriptId(location.getFileName()), "lineNumber", location.getLine() - 1,
                                     "columnNumber", 0));
            }
        }

        result.put("breakpointId", id);
        result.put("locations", locations);

        return result;
    }

    /**
     * Finds the source of a script file of the attached target.
     */
    private @NotNull String findScriptSource(@NotNull String scriptId) {
        InspectedTarget target = this.inspector.findInspected();
        String source = target == null ? null : target.findScriptSource(scriptId);

        if (source == null) {
            throw Exceptions.newIllegalArgumentException(NO_SCRIPT_MESSAGE, scriptId);
        }

        return source;
    }

    /**
     * Called when the inspector attached to another target: removes the objects of the previous target and, with the {@code Runtime} events
     * enabled, replaces the execution contexts; with the {@code Debugger} events enabled, sends the scripts.
     *
     * @param target the attached target
     */
    void onTargetAttached(@NotNull InspectedTarget target) {
        this.objects.clear();

        if (this.runtimeEnabled) {
            this.sendEvent("Runtime.executionContextsCleared", Map.of());
            this.sendContexts(target);
        }

        if (this.debuggerEnabled) {
            this.sendScripts(target);
        }
    }

    /**
     * Called when the inspector detached its target: removes the objects of the target and, with the {@code Runtime} events enabled, clears the
     * execution contexts.
     */
    void onTargetDetached() {
        this.objects.clear();

        if (this.runtimeEnabled) {
            this.sendEvent("Runtime.executionContextsCleared", Map.of());
        }
    }

    /**
     * Sends the {@code Debugger.paused} event within the pause, with the frames of the paused call, their scopes and {@code this} as remote
     * objects of the group {@value #BACKTRACE_GROUP}.
     *
     * @param target   the attached target
     * @param frames   the frames, the innermost first
     * @param frameIds the ids of the frames
     * @param reason   the reason
     * @param data     the thrown value, or {@code null} for none
     * @param hits     the ids of the breakpoints that pause
     * @throws ScriptException if the memory or the budget runs out
     */
    void sendPaused(@NotNull InspectedTarget target, @NotNull List<ScriptDebugFrame> frames, @NotNull List<String> frameIds, @NotNull String reason,
                    @Nullable ScriptDebugValue data, @NotNull List<String> hits) throws ScriptException {
        if (!this.isDebuggerEnabled()) {
            return;
        }

        ScriptDebugger debugger = target.getDebugger();
        InspectorObjects.Origin origin = new InspectorObjects.Origin(BACKTRACE_GROUP, target.getDefaultContext(), false);
        List<Object> callFrames = new ArrayList<>();
        Map<String, Object> parameters = new LinkedHashMap<>();

        for (int index = 0; index < frames.size(); index++) {
            ScriptDebugFrame frame = frames.get(index);
            Map<String, Object> callFrame = new LinkedHashMap<>();
            List<Object> scopeChain = new ArrayList<>();

            for (ScriptDebugScope scope : debugger.getScopes(frame)) {
                String type = switch (scope.getType()) {
                    case LOCAL -> "local";
                    case CLOSURE -> "closure";
                    case GLOBAL -> "global";
                };

                scopeChain.add(Map.of("type", type, "object", this.objects.createRemoteObject(target, scope.getObject(), origin, false)));
            }

            callFrame.put("callFrameId", frameIds.get(index));
            callFrame.put("functionName", frame.getFunctionName());
            callFrame.put("location", Map.of("scriptId", target.getScriptId(frame.getFileName()), "lineNumber", Math.max(frame.getLine() - 1, 0),
                                             "columnNumber", Math.max(frame.getColumn() - 1, 0)));
            callFrame.put("url", frame.getFileName());
            callFrame.put("scopeChain", scopeChain);
            callFrame.put("this", this.objects.createRemoteObject(target, debugger.getThis(frame), origin, false));

            callFrames.add(callFrame);
        }

        parameters.put("callFrames", callFrames);
        parameters.put("reason", reason);
        parameters.put("hitBreakpoints", hits);

        if (data != null) {
            parameters.put("data", this.objects.createRemoteObject(target, data, origin, true));
        }

        this.sendEvent("Debugger.paused", parameters);
    }

    /**
     * Sends the {@code Debugger.resumed} event and releases the remote objects of the paused call, within the pause.
     *
     * @param target the attached target
     */
    void sendResumed(@NotNull InspectedTarget target) {
        this.objects.releaseGroup(target, BACKTRACE_GROUP);

        if (this.isDebuggerEnabled()) {
            this.sendEvent("Debugger.resumed", Map.of());
        }
    }

    /**
     * Sends the {@code Debugger.scriptParsed} event of each script file of a target.
     *
     * @param target the target
     */
    void sendScripts(@NotNull InspectedTarget target) {
        for (Map<String, Object> script : target.createScriptDescriptions()) {
            this.sendEvent("Debugger.scriptParsed", script);
        }
    }

    /**
     * Sends the {@code Runtime.executionContextCreated} event of each execution context of a target.
     *
     * @param target the target
     */
    void sendContexts(@NotNull InspectedTarget target) {
        for (InspectedTarget.ExecutionContext context : target.getContexts()) {
            this.sendEvent("Runtime.executionContextCreated", Map.of("context", context.createDescription()));
        }
    }

    /**
     * Releases the objects of the session and removes its requests whose promise is pending, on the host's thread between the calls of the
     * machine or within a pause.
     *
     * @param target the attached target
     */
    void releaseObjects(@NotNull InspectedTarget target) {
        this.inspector.getPromises().drop(target, this);
        this.objects.releaseAll(target);
    }

    /**
     * Queues an event for the writer.
     *
     * @param method     the method of the event with its domain
     * @param parameters the parameters
     */
    private void sendEvent(@NotNull String method, @NotNull Map<String, Object> parameters) {
        this.sendText(ScriptInspector.createEvent(method, parameters));
    }

    /**
     * Queues the answer of a request for the writer.
     *
     * @param request the request
     * @param message the answer, already JSON
     */
    void sendAnswer(@NotNull ScriptInspectorRequest request, @NotNull String message) {
        this.openRequests.remove(request);
        this.sendText(message);
    }

    /**
     * Queues a message, already JSON, for the writer. Does not block. If {@link InspectorOutput#MESSAGE_LIMIT} messages are queued, closes the
     * connection without a close frame.
     *
     * @param message the message
     */
    void sendText(@NotNull String message) {
        if (!this.isClosed() && !this.output.add(message)) {
            this.cut();
        }
    }

    /**
     * Queues a log line, already JSON, for the writer. If {@link InspectorOutput#LOG_LINE_LIMIT} log lines are queued, the oldest one is
     * removed.
     *
     * @param message the log line
     */
    void sendLogLine(@NotNull String message) {
        this.output.addLogLine(message);
    }

    /**
     * Ends the session when the inspector stops: answers the open requests and all later ones with an error. The writer sends the queued
     * messages, then the close frame.
     */
    void finish() {
        this.finishing = true;

        for (ScriptInspectorRequest request : this.openRequests) {
            request.fail(STOPPED_MESSAGE);
        }

        this.output.end();
    }

    /**
     * Waits until the writer has finished or the deadline has passed, then closes the connection.
     *
     * @param deadline the end of the wait, from {@link System#nanoTime()}
     */
    void awaitFinished(long deadline) {
        try {
            this.written.await(deadline - System.nanoTime(), TimeUnit.NANOSECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }

        this.cut();
    }

    /**
     * Sends the close frame, closes the connection and removes the session from the inspector. Open requests are not answered.
     */
    void close() {
        if (this.closed.compareAndSet(false, true)) {
            this.connection.close(WebSocketConnection.CLOSE_GOING_AWAY);
            this.remove();
        }
    }

    /**
     * Closes the connection without a close frame and removes the session from the inspector.
     */
    private void cut() {
        if (this.closed.compareAndSet(false, true)) {
            this.remove();
        }
    }

    private void remove() {
        try {
            this.socket.close();
        } catch (IOException exception) {
            // The socket is closed either way.
        }

        this.written.countDown();
        this.openRequests.clear();
        this.inspector.removeSession(this);
    }
}
