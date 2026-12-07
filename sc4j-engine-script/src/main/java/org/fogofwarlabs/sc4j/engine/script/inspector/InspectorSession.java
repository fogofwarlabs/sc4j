package org.fogofwarlabs.sc4j.engine.script.inspector;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.json.JsonReader;
import org.fogofwarlabs.sc4j.base.json.JsonWriterUtils;
import org.fogofwarlabs.sc4j.engine.script.ScriptBreakpoint;
import org.fogofwarlabs.sc4j.engine.script.ScriptDebugFrame;
import org.fogofwarlabs.sc4j.engine.script.ScriptDebugResult;
import org.fogofwarlabs.sc4j.engine.script.ScriptDebugScope;
import org.fogofwarlabs.sc4j.engine.script.ScriptDebugValue;
import org.fogofwarlabs.sc4j.engine.script.ScriptDebugger;
import org.fogofwarlabs.sc4j.engine.script.ScriptException;
import org.fogofwarlabs.sc4j.engine.script.ScriptNull;
import org.fogofwarlabs.sc4j.engine.script.ScriptSyntaxProblem;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/**
 * Serves one DevTools connection: reads its Chrome DevTools Protocol requests, answers them, and sends it the events of the inspector.
 * <p>
 * The session answers the {@code Runtime} domain: {@code enable} and {@code disable}, {@code evaluate}, {@code callFunctionOn},
 * {@code getProperties}, {@code releaseObject} and {@code releaseObjectGroup}, which run on the host's thread between the calls of the
 * machine or within a pause of the debugger ({@link #runTask}), and {@code compileScript}, {@code globalLexicalScopeNames},
 * {@code getIsolateId} and {@code getHeapUsage}, which it answers at once. Of the {@code Debugger} domain it answers {@code enable}, which
 * sends a {@code Debugger.scriptParsed} event for each script file of the target, {@code getScriptSource}, the breakpoints by URL with their
 * conditions, the pause on exceptions, the pause request, {@code resume} and the steps at once, and {@code evaluateOnCallFrame} within the
 * pause ({@link InspectorDebugger}). Any other method, of any domain, gets an empty result, so that DevTools works without a profiler or pages.
 * <p>
 * An evaluation with {@code throwOnSideEffect}, which DevTools sends while the console's text is typed, runs only a name or a chain of property
 * reads, as an inspection; any other text is refused. A request that waits longer than the timeout, while the host runs no requests and the
 * debugger does not pause, is answered with an error.
 * <p>
 * One thread reads the connection and one writes it; the host's thread or the pause runs the tasks.
 */
final class InspectorSession {
    /**
     * The largest length of a request in bytes.
     */
    static final int MAXIMUM_MESSAGE_LENGTH = 16 * 1024 * 1024;

    private static final int OUTGOING_LIMIT = 10_000;
    private static final long WRITER_POLL_MILLISECONDS = 250;
    private static final @NotNull String WRITER_THREAD_NAME = "sc4j-devtools-writer";

    private static final int SERVER_ERROR = -32000;
    private static final @NotNull String NO_TARGET_MESSAGE = "No script machine is attached.";
    private static final @NotNull String NO_RUN_MESSAGE = "The host ran no requests: it is paused or has ended.";
    private static final @NotNull String NO_OBJECT_MESSAGE = "Could not find object with given id";
    private static final @NotNull String NO_CONTEXT_MESSAGE = "Cannot find context with specified id";
    private static final @NotNull String NO_SCRIPT_MESSAGE = "No script for id: {0}";
    private static final @NotNull String NO_BREAKPOINTS_MESSAGE = "Only breakpoints by URL are supported.";
    private static final @NotNull String NO_CALL_FRAME_MESSAGE = "Could not find call frame with given id";

    private static final @NotNull String BACKTRACE_GROUP = "backtrace";
    private static final @NotNull String SET_LAST_RESULT_FUNCTION = "function (value) { this.$_ = value; }";
    private static final @NotNull Map<String, ScriptDebugger.ExceptionPause> EXCEPTION_PAUSES = Map.of(
            "none", ScriptDebugger.ExceptionPause.NONE, "uncaught", ScriptDebugger.ExceptionPause.UNCAUGHT,
            "caught", ScriptDebugger.ExceptionPause.ALL, "all", ScriptDebugger.ExceptionPause.ALL
    );

    private static final @NotNull String COMPILE_SOURCE_NAME = "<console>";
    private static final @NotNull String END_OF_INPUT_MESSAGE = "end of input";
    private static final @NotNull String INCOMPLETE_DESCRIPTION = "SyntaxError: Unexpected end of input";
    private static final @NotNull String SIDE_EFFECT_DESCRIPTION = "EvalError: Possible side-effect in debug-evaluate";
    /**
     * A name or a chain of property reads with names, numbers and string literals: the text that an evaluation with
     * {@code throwOnSideEffect} runs.
     */
    private static final @NotNull Pattern PROPERTY_READS = Pattern.compile(
            "\\s*(this|[A-Za-z_$][\\w$]*)(\\s*(\\.\\s*[A-Za-z_$][\\w$]*|\\[\\s*(\\d+|'[^'\\\\]*'|\"[^\"\\\\]*\")\\s*]))*\\s*"
    );

    /**
     * Represents a call that the console runs and that answers a request.
     */
    @FunctionalInterface
    private interface ConsoleRequest {
        @NotNull Map<String, Object> run(@NotNull ScriptDebugger debugger, @NotNull ScriptDebugValue scope) throws ScriptException;
    }

    private static @NotNull Map<String, Object> createResponse(long requestId, @NotNull String key, @NotNull Map<String, Object> value) {
        Map<String, Object> response = new LinkedHashMap<>();

        response.put("id", requestId);
        response.put(key, value);

        return response;
    }

    private static @NotNull Map<String, Object> createError(@NotNull String message) {
        Map<String, Object> error = new LinkedHashMap<>();

        error.put("code", SERVER_ERROR);
        error.put("message", message);

        return error;
    }

    /**
     * Creates the result of an evaluation that threw: the thrown value and the exception details.
     */
    private static @NotNull Map<String, Object> createExceptionResult(@NotNull Map<String, Object> details) {
        Map<String, Object> result = new LinkedHashMap<>();

        result.put("result", details.get("exception"));
        result.put("exceptionDetails", details);

        return result;
    }

    /**
     * Creates the result of an evaluation that did not run, with an error of a description.
     */
    private static @NotNull Map<String, Object> createRefusalResult(@NotNull String description) {
        Map<String, Object> thrown = new LinkedHashMap<>();
        Map<String, Object> details = new LinkedHashMap<>();

        thrown.put("type", "object");
        thrown.put("subtype", "error");
        thrown.put("className", description.substring(0, description.indexOf(':')));
        thrown.put("description", description);

        details.put("exceptionId", 0);
        details.put("text", "Uncaught");
        details.put("lineNumber", 0);
        details.put("columnNumber", 0);
        details.put("exception", thrown);

        return createExceptionResult(details);
    }

    /**
     * Tells whether a syntax error is one of an incomplete text: the compiler reached the end of the input, or found the error after the
     * text's last character that is no white space.
     */
    private static boolean isIncomplete(@NotNull String source, @NotNull ScriptSyntaxProblem error) {
        if (error.getMessage().toLowerCase(Locale.ROOT).contains(END_OF_INPUT_MESSAGE)) {
            return true;
        }

        int offset = 0;

        for (int line = 1; line < error.getLine() && offset >= 0; line++) {
            offset = source.indexOf('\n', offset);
            offset = offset < 0 ? -1 : offset + 1;
        }

        return offset >= 0 && offset + Math.max(error.getColumn() - 1, 0) > source.stripTrailing().length() - 1;
    }

    private static @Nullable String findString(@NotNull Map<String, Object> parameters, @NotNull String key) {
        return parameters.get(key) instanceof String value ? value : null;
    }

    private static @NotNull String requireString(@NotNull Map<String, Object> parameters, @NotNull String key) {
        if (!(parameters.get(key) instanceof String value)) {
            throw Exceptions.newIllegalArgumentException("Invalid parameters: {0} is missing.", key);
        }

        return value;
    }

    private static boolean isSet(@NotNull Map<String, Object> parameters, @NotNull String key) {
        return Boolean.TRUE.equals(parameters.get(key));
    }

    @SuppressWarnings("unchecked")
    private static @NotNull Map<String, Object> findObject(@Nullable Object value) {
        return value instanceof Map<?, ?> map ? (Map<String, Object>) map : Map.of();
    }


    private final @NotNull ScriptInspector inspector;

    private final @NotNull Socket socket;
    private final @NotNull WebSocketConnection connection;

    private final @NotNull String targetId;

    private final @NotNull BlockingQueue<String> outgoing;
    private final @NotNull Queue<InspectorTask> pending;

    private final @NotNull InspectorObjects objects;

    private volatile boolean runtimeEnabled;
    private volatile boolean debuggerEnabled;

    private volatile boolean closed;

    /**
     * Creates an {@link InspectorSession} instance over a connection whose WebSocket handshake is done.
     *
     * @param inspector  the inspector
     * @param socket     the socket of the connection
     * @param connection the WebSocket connection over the socket
     * @param targetId   the id of the inspector's target
     */
    InspectorSession(@NotNull ScriptInspector inspector, @NotNull Socket socket, @NotNull WebSocketConnection connection, @NotNull String targetId) {
        this.inspector = inspector;

        this.socket     = socket;
        this.connection = connection;

        this.targetId = targetId;

        this.outgoing = new LinkedBlockingQueue<>(OUTGOING_LIMIT);
        this.pending  = new ConcurrentLinkedQueue<>();

        this.objects = new InspectorObjects();

        this.runtimeEnabled  = false;
        this.debuggerEnabled = false;

        this.closed = false;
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
        return this.debuggerEnabled && !this.closed;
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
     * Reads and answers the requests on the calling thread until the connection ends, with a writer thread of its own; then closes the session.
     */
    void run() {
        Thread.ofPlatform().daemon().name(WRITER_THREAD_NAME).start(this::writeMessages);

        try {
            for (String message = this.connection.readMessage(); message != null && !this.closed; message = this.connection.readMessage()) {
                this.handleMessage(message);
            }
        } catch (IOException exception) {
            // The connection ended.
        } finally {
            this.close();
        }
    }

    private void writeMessages() {
        try {
            while (!this.closed) {
                String message = this.outgoing.poll(WRITER_POLL_MILLISECONDS, TimeUnit.MILLISECONDS);

                if (message != null) {
                    this.connection.writeText(message);
                }

                this.expireTasks();
            }
        } catch (IOException exception) {
            this.close();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            this.close();
        }
    }

    /**
     * Answers with an error the tasks that waited longer than the timeout for a frame or a pause.
     */
    private void expireTasks() {
        long now = System.nanoTime();

        for (Iterator<InspectorTask> iterator = this.pending.iterator(); iterator.hasNext(); ) {
            InspectorTask task = iterator.next();

            if (task.isClaimed()) {
                iterator.remove();
            } else if (now - task.getCreatedNanoseconds() > ScriptInspector.TASK_TIMEOUT_NANOSECONDS && task.claim()) {
                iterator.remove();
                this.answerUnavailable(task.getRequestId(), task.getMethod(), NO_RUN_MESSAGE);
            }
        }
    }

    private void handleMessage(@NotNull String text) {
        Map<String, Object> message;

        try {
            message = findObject(JsonReader.parse(text.getBytes(StandardCharsets.UTF_8)));
        } catch (IOException exception) {
            return;
        }

        if (!(message.get("id") instanceof Number id) || !(message.get("method") instanceof String method)) {
            return;
        }

        long requestId = id.longValue();
        Map<String, Object> parameters = findObject(message.get("params"));

        try {
            this.dispatch(requestId, method, parameters);
        } catch (RuntimeException exception) {
            this.send(createResponse(requestId, "error", createError(String.valueOf(exception.getMessage()))));
        }
    }

    private void dispatch(long requestId, @NotNull String method, @NotNull Map<String, Object> parameters) {
        InspectorDebugger debugger = this.inspector.getDebugger();

        switch (method) {
            case "Runtime.enable" -> {
                this.inspector.enableRuntime(this);
                this.reply(requestId, Map.of());
            }
            case "Runtime.disable" -> {
                this.runtimeEnabled = false;
                this.reply(requestId, Map.of());
            }
            case "Runtime.evaluate",
                 "Runtime.callFunctionOn",
                 "Runtime.getProperties",
                 "Runtime.releaseObject",
                 "Runtime.releaseObjectGroup",
                 "Debugger.evaluateOnCallFrame" -> this.queueTask(requestId, method, parameters);
            case "Runtime.compileScript" -> this.reply(requestId, this.compileScript(parameters));
            case "Runtime.globalLexicalScopeNames" -> this.reply(requestId, Map.of("names", List.of()));
            case "Runtime.getIsolateId" -> this.reply(requestId, Map.of("id", this.targetId));
            case "Runtime.getHeapUsage" -> this.reply(requestId, Map.of("usedSize", 0, "totalSize", 0));
            case "Debugger.enable" -> {
                this.reply(requestId, Map.of("debuggerId", this.targetId));
                this.inspector.enableDebugger(this);
            }
            case "Debugger.disable" -> {
                this.debuggerEnabled = false;
                this.reply(requestId, Map.of());
                debugger.updateEnabled();
            }
            case "Debugger.getScriptSource" -> {
                String source = this.findScriptSource(requireString(parameters, "scriptId"));

                this.reply(requestId, Map.of("scriptSource", source));
            }
            case "Debugger.getPossibleBreakpoints" -> this.reply(requestId, Map.of("locations", List.of()));
            case "Debugger.setBreakpointByUrl" -> this.reply(requestId, this.setBreakpointByUrl(parameters));
            case "Debugger.removeBreakpoint" -> {
                debugger.removeBreakpoint(requireString(parameters, "breakpointId"));
                this.reply(requestId, Map.of());
            }
            case "Debugger.setBreakpointsActive" -> {
                debugger.setActive(isSet(parameters, "active"));
                this.reply(requestId, Map.of());
            }
            case "Debugger.setPauseOnExceptions" -> {
                debugger.setExceptionPause(EXCEPTION_PAUSES.getOrDefault(findString(parameters, "state"), ScriptDebugger.ExceptionPause.NONE));
                this.reply(requestId, Map.of());
            }
            case "Debugger.pause" -> {
                debugger.requestPause();
                this.reply(requestId, Map.of());
            }
            case "Debugger.resume" -> {
                debugger.resume(InspectorDebugger.Step.NONE);
                this.reply(requestId, Map.of());
            }
            case "Debugger.stepOver" -> {
                debugger.resume(InspectorDebugger.Step.OVER);
                this.reply(requestId, Map.of());
            }
            case "Debugger.stepInto" -> {
                debugger.resume(InspectorDebugger.Step.INTO);
                this.reply(requestId, Map.of());
            }
            case "Debugger.stepOut" -> {
                debugger.resume(InspectorDebugger.Step.OUT);
                this.reply(requestId, Map.of());
            }
            case "Debugger.setBreakpoint",
                 "Debugger.setBreakpointOnFunctionCall" -> this.send(createResponse(requestId, "error", createError(NO_BREAKPOINTS_MESSAGE)));
            default -> this.reply(requestId, Map.of());
        }
    }

    private void queueTask(long requestId, @NotNull String method, @NotNull Map<String, Object> parameters) {
        if (this.inspector.findInspected() == null) {
            this.answerUnavailable(requestId, method, NO_TARGET_MESSAGE);

            return;
        }

        InspectorTask task = new InspectorTask(this, requestId, method, parameters, System.nanoTime());

        this.pending.add(task);
        this.inspector.queue(task);
    }

    /**
     * Answers a request that cannot run: an evaluation with an error result, a release with an empty result, anything else with an error.
     */
    private void answerUnavailable(long requestId, @NotNull String method, @NotNull String message) {
        switch (method) {
            case "Runtime.evaluate",
                 "Runtime.callFunctionOn",
                 "Debugger.evaluateOnCallFrame" -> this.reply(requestId, createRefusalResult("Error: " + message));
            case "Runtime.releaseObject", "Runtime.releaseObjectGroup" -> this.reply(requestId, Map.of());
            default -> this.send(createResponse(requestId, "error", createError(message)));
        }
    }

    /**
     * Checks whether a text compiles as console code, as DevTools asks before it evaluates a line: an incomplete text gives the error that
     * makes DevTools wait for more lines. The check compiles the text without running it, at once on the session's thread: within a pause as a
     * task of the pause, else as one machine call between the calls of the host's thread.
     */
    private @NotNull Map<String, Object> compileScript(@NotNull Map<String, Object> parameters) {
        String expression = requireString(parameters, "expression");
        InspectedTarget target = this.inspector.findInspected();

        if (target == null) {
            return Map.of();
        }

        ScriptSyntaxProblem error;

        try {
            error = target.getDebugger().getMachine().checkSyntax(COMPILE_SOURCE_NAME, expression);
        } catch (ScriptException exception) {
            return Map.of("exceptionDetails", this.objects.createExceptionDetails(target, exception));
        }

        if (error == null) {
            return Map.of();
        }

        if (isIncomplete(expression, error)) {
            return createRefusalResult(INCOMPLETE_DESCRIPTION);
        }

        Map<String, Object> details = this.objects.createErrorDetails(target, error.getErrorName(), error.getErrorName() + ": " + error.getMessage());

        details.put("lineNumber", Math.max(error.getLine() - 1, 0));
        details.put("columnNumber", Math.max(error.getColumn() - 1, 0));

        return Map.of("exceptionDetails", details);
    }

    /**
     * Adds a breakpoint by {@code url} or {@code urlRegex} at {@code lineNumber}, with an optional {@code condition}; its locations are the
     * first lines with code from that line on, in each script file of the attached target that it matches and whose code at that line the
     * machine holds ({@link InspectorDebugger#findLocations}).
     */
    private @NotNull Map<String, Object> setBreakpointByUrl(@NotNull Map<String, Object> parameters) {
        String url = findString(parameters, "url");
        String urlRegex = findString(parameters, "urlRegex");

        if (url == null && urlRegex == null || !(parameters.get("lineNumber") instanceof Number lineNumber)) {
            throw Exceptions.newIllegalArgumentException("Invalid parameters: url or urlRegex and lineNumber are missing.");
        }

        int line = lineNumber.intValue();
        String id = this.inspector.getDebugger().addBreakpoint(this, url, url == null ? Pattern.compile(urlRegex) : null, line + 1,
                                                               findString(parameters, "condition"));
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
     * Called when the inspector attached to another target: forgets the objects of the previous target and, with the {@code Runtime} events
     * enabled, replaces the execution contexts; with the {@code Debugger} events enabled, sends the scripts.
     *
     * @param target the attached target
     */
    void onTargetAttached(@NotNull InspectedTarget target) {
        this.objects.clear();

        if (this.runtimeEnabled) {
            this.send(Map.of("method", "Runtime.executionContextsCleared", "params", Map.of()));
            this.sendContexts(target);
        }

        if (this.debuggerEnabled) {
            this.sendScripts(target);
        }
    }

    /**
     * Called when the inspector left its target: forgets the objects of the target and, with the {@code Runtime} events enabled, clears the
     * execution contexts.
     */
    void onTargetDetached() {
        this.objects.clear();

        if (this.runtimeEnabled) {
            this.send(Map.of("method", "Runtime.executionContextsCleared", "params", Map.of()));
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

        this.send(Map.of("method", "Debugger.paused", "params", parameters));
    }

    /**
     * Sends the {@code Debugger.resumed} event and releases the remote objects of the paused call, within the pause.
     *
     * @param target the attached target
     */
    void sendResumed(@NotNull InspectedTarget target) {
        this.objects.releaseGroup(target, BACKTRACE_GROUP);

        if (this.isDebuggerEnabled()) {
            this.send(Map.of("method", "Debugger.resumed", "params", Map.of()));
        }
    }

    /**
     * Sends the {@code Debugger.scriptParsed} event of each script file of a target.
     *
     * @param target the target
     */
    void sendScripts(@NotNull InspectedTarget target) {
        for (Map<String, Object> script : target.createScriptDescriptions()) {
            this.send(Map.of("method", "Debugger.scriptParsed", "params", script));
        }
    }

    /**
     * Sends the {@code Runtime.executionContextCreated} event of each execution context of a target.
     *
     * @param target the target
     */
    void sendContexts(@NotNull InspectedTarget target) {
        for (InspectedTarget.ExecutionContext context : target.getContexts()) {
            this.send(Map.of("method", "Runtime.executionContextCreated", "params", Map.of("context", context.createDescription())));
        }
    }

    /**
     * Runs a task on the host's thread between the calls of the machine or within a pause, and answers it.
     *
     * @param task   the task, claimed by the caller
     * @param target the attached target
     */
    void runTask(@NotNull InspectorTask task, @NotNull InspectedTarget target) {
        Map<String, Object> parameters = task.getParameters();

        this.pending.remove(task);

        try {
            Map<String, Object> result = switch (task.getMethod()) {
                case "Runtime.evaluate" -> this.evaluate(parameters, target);
                case "Runtime.callFunctionOn" -> this.callFunctionOn(parameters, target);
                case "Runtime.getProperties" -> this.getProperties(parameters, target);
                case "Debugger.evaluateOnCallFrame" -> this.evaluateOnCallFrame(parameters, target);
                case "Runtime.releaseObject" -> {
                    this.objects.release(target, requireString(parameters, "objectId"));

                    yield Map.of();
                }
                case "Runtime.releaseObjectGroup" -> {
                    this.objects.releaseGroup(target, requireString(parameters, "objectGroup"));

                    yield Map.of();
                }
                default -> Map.of();
            };

            this.reply(task.getRequestId(), result);
        } catch (RuntimeException exception) {
            this.send(createResponse(task.getRequestId(), "error", createError(String.valueOf(exception.getMessage()))));
        }
    }

    /**
     * Runs {@code Runtime.evaluate}: the expression in the scope of the requested execution context; with the command line API its value
     * becomes {@code $_} of the scope.
     */
    private @NotNull Map<String, Object> evaluate(@NotNull Map<String, Object> parameters, @NotNull InspectedTarget target) {
        String expression = requireString(parameters, "expression");
        InspectedTarget.ExecutionContext context = this.findContext(parameters, target, "contextId");
        boolean throwOnSideEffect = isSet(parameters, "throwOnSideEffect");

        if (throwOnSideEffect && !PROPERTY_READS.matcher(expression).matches()) {
            return createRefusalResult(SIDE_EFFECT_DESCRIPTION);
        }

        String group = Objects.requireNonNullElse(findString(parameters, "objectGroup"), "");
        InspectorObjects.Origin origin = new InspectorObjects.Origin(group, context, throwOnSideEffect);
        boolean lastResult = isSet(parameters, "includeCommandLineAPI") && !throwOnSideEffect;

        return this.runConsole(target, origin, (debugger, scope) -> {
            ScriptDebugResult result = debugger.evaluate(scope, scope, expression);

            if (lastResult && !result.isThrown()) {
                debugger.release(debugger.callFunction(SET_LAST_RESULT_FUNCTION, scope, result.getValue()).getValue());
            }

            return this.createResult(target, result, origin, parameters);
        });
    }

    /**
     * Runs {@code Runtime.callFunctionOn}: a function declaration called on an object by id, or on the console's scope.
     */
    private @NotNull Map<String, Object> callFunctionOn(@NotNull Map<String, Object> parameters, @NotNull InspectedTarget target) {
        String declaration = requireString(parameters, "functionDeclaration");
        String objectId = findString(parameters, "objectId");
        InspectorObjects.Entry thisEntry = objectId == null ? null : this.requireEntry(objectId);
        String group = Objects.requireNonNullElse(findString(parameters, "objectGroup"), "");
        InspectorObjects.Origin origin;

        if (thisEntry != null) {
            origin = new InspectorObjects.Origin(group, thisEntry.getOrigin().getContext(), thisEntry.getOrigin().isInspection());
        } else {
            String idKey = parameters.containsKey("executionContextId") ? "executionContextId" : "contextId";

            origin = new InspectorObjects.Origin(group, this.findContext(parameters, target, idKey), false);
        }

        if (isSet(parameters, "throwOnSideEffect")) {
            return createRefusalResult(SIDE_EFFECT_DESCRIPTION);
        }

        List<?> arguments = parameters.get("arguments") instanceof List<?> list ? list : List.of();

        return this.runConsole(target, origin, (debugger, scope) -> {
            List<ScriptDebugValue> temporaries = new ArrayList<>();

            try {
                Object[] values = new Object[arguments.size()];

                for (int index = 0; index < values.length; index++) {
                    values[index] = this.toArgument(debugger, findObject(arguments.get(index)), temporaries);
                }

                ScriptDebugValue thisValue = thisEntry == null ? scope : thisEntry.getValue();

                return this.createResult(target, debugger.callFunction(declaration, thisValue, values), origin, parameters);
            } finally {
                for (ScriptDebugValue temporary : temporaries) {
                    debugger.release(temporary);
                }
            }
        });
    }

    /**
     * Runs {@code Runtime.getProperties}: the properties of an object by id, read in the object's execution context.
     */
    private @NotNull Map<String, Object> getProperties(@NotNull Map<String, Object> parameters, @NotNull InspectedTarget target) {
        InspectorObjects.Entry entry = this.requireEntry(requireString(parameters, "objectId"));
        boolean ownProperties = isSet(parameters, "ownProperties");
        boolean accessorPropertiesOnly = isSet(parameters, "accessorPropertiesOnly");
        boolean nonIndexedOnly = isSet(parameters, "nonIndexedPropertiesOnly");
        boolean preview = isSet(parameters, "generatePreview");

        InspectorObjects.Origin origin = entry.getOrigin();

        try {
            return Objects.requireNonNull(origin.getContext().getContext().run(target.getDebugger(), origin.isInspection(), scope -> {
                return this.objects.getProperties(target, entry, ownProperties, accessorPropertiesOnly, nonIndexedOnly, preview);
            }));
        } catch (ScriptException exception) {
            Map<String, Object> result = new LinkedHashMap<>();

            result.put("result", List.of());
            result.put("exceptionDetails", this.objects.createExceptionDetails(target, exception));

            return result;
        }
    }

    /**
     * Runs {@code Debugger.evaluateOnCallFrame}: the expression in the scopes of a frame of the paused call, within the default context.
     */
    private @NotNull Map<String, Object> evaluateOnCallFrame(@NotNull Map<String, Object> parameters, @NotNull InspectedTarget target) {
        ScriptDebugFrame frame = this.inspector.getDebugger().findPausedFrame(requireString(parameters, "callFrameId"));
        String expression = requireString(parameters, "expression");

        if (frame == null) {
            throw Exceptions.newIllegalArgumentException(NO_CALL_FRAME_MESSAGE);
        }

        if (isSet(parameters, "throwOnSideEffect") && !PROPERTY_READS.matcher(expression).matches()) {
            return createRefusalResult(SIDE_EFFECT_DESCRIPTION);
        }

        String group = Objects.requireNonNullElse(findString(parameters, "objectGroup"), "");
        InspectorObjects.Origin origin = new InspectorObjects.Origin(group, target.getDefaultContext(), false);

        return this.runConsole(target, origin, (debugger, scope) -> {
            return this.createResult(target, debugger.evaluate(frame, expression), origin, parameters);
        });
    }

    /**
     * Runs a call of console code in the origin's execution context; an error that ends the call, such as the step limit, becomes the result's
     * exception details.
     */
    private @NotNull Map<String, Object> runConsole(@NotNull InspectedTarget target, @NotNull InspectorObjects.Origin origin,
                                                    @NotNull ConsoleRequest request) {
        ScriptDebugger debugger = target.getDebugger();
        ScriptInspectorContext context = origin.getContext().getContext();

        try {
            return Objects.requireNonNull(context.run(debugger, origin.isInspection(), scope -> request.run(debugger, scope)));
        } catch (ScriptException exception) {
            return createExceptionResult(this.objects.createExceptionDetails(target, exception));
        }
    }

    /**
     * Creates the result of a call: the value by reference, or as JSON when the request asks for it, or the thrown value with the exception
     * details.
     */
    private @NotNull Map<String, Object> createResult(@NotNull InspectedTarget target, @NotNull ScriptDebugResult result,
                                                      @NotNull InspectorObjects.Origin origin,
                                                      @NotNull Map<String, Object> parameters) throws ScriptException {
        if (result.isThrown()) {
            return createExceptionResult(this.objects.createExceptionDetails(target, result.getValue(), origin));
        }

        Map<String, Object> created = new LinkedHashMap<>();

        created.put("result", isSet(parameters, "returnByValue") ? this.objects.createValueObject(target.getDebugger(), result.getValue())
                                                                 : this.objects.createRemoteObject(target, result.getValue(), origin,
                                                                                                   isSet(parameters, "generatePreview")));

        return created;
    }

    /**
     * Converts a {@code CallArgument} of the Chrome DevTools Protocol to an argument of {@link ScriptDebugger#callFunction}; a value that the
     * conversion creates is added to the temporaries.
     */
    private @Nullable Object toArgument(@NotNull ScriptDebugger debugger, @NotNull Map<String, Object> argument,
                                        @NotNull List<ScriptDebugValue> temporaries) throws ScriptException {
        if (argument.get("objectId") instanceof String objectId) {
            return this.requireEntry(objectId).getValue();
        }

        if (argument.get("unserializableValue") instanceof String text) {
            return switch (text) {
                case "NaN" -> Double.NaN;
                case "Infinity" -> Double.POSITIVE_INFINITY;
                case "-Infinity" -> Double.NEGATIVE_INFINITY;
                case "-0" -> -0.0;
                default -> {
                    if (!text.matches("-?\\d+n")) {
                        throw Exceptions.newIllegalArgumentException("Invalid unserializable value: {0}", text);
                    }

                    ScriptDebugValue bigInt = debugger.evaluate(text).getValue();

                    temporaries.add(bigInt);

                    yield bigInt;
                }
            };
        }

        if (!argument.containsKey("value")) {
            return null;
        }

        Object value = argument.get("value");

        return value == null ? ScriptNull.INSTANCE : value;
    }

    private @NotNull InspectorObjects.Entry requireEntry(@NotNull String objectId) {
        InspectorObjects.Entry entry = this.objects.findEntry(objectId);

        if (entry == null) {
            throw Exceptions.newIllegalArgumentException(NO_OBJECT_MESSAGE);
        }

        return entry;
    }

    private @NotNull InspectedTarget.ExecutionContext findContext(@NotNull Map<String, Object> parameters, @NotNull InspectedTarget target,
                                                                  @NotNull String idKey) {
        int contextId = parameters.get(idKey) instanceof Number number ? number.intValue() : -1;
        InspectedTarget.ExecutionContext context = target.findContext(contextId, findString(parameters, "uniqueContextId"));

        if (context == null) {
            throw Exceptions.newIllegalArgumentException(NO_CONTEXT_MESSAGE);
        }

        return context;
    }

    private void reply(long requestId, @NotNull Map<String, Object> result) {
        this.send(createResponse(requestId, "result", result));
    }

    /**
     * Sends a message, as JSON, through the writer thread; a session whose writer falls too far behind is closed.
     *
     * @param message the message
     */
    void send(@NotNull Map<String, Object> message) {
        this.sendText(JsonWriterUtils.write(message));
    }

    /**
     * Sends a message, already JSON, through the writer thread; a session whose writer falls too far behind is closed without a close frame,
     * so that the caller never waits for the connection.
     *
     * @param message the message
     */
    void sendText(@NotNull String message) {
        if (!this.closed && !this.outgoing.offer(message)) {
            this.closed = true;

            this.closeSocket();
            this.inspector.removeSession(this);
        }
    }

    /**
     * Closes the connection and leaves the inspector's sessions; the tasks that wait are answered by no one.
     */
    void close() {
        if (this.closed) {
            return;
        }

        this.closed = true;

        this.connection.close(WebSocketConnection.CLOSE_GOING_AWAY);
        this.closeSocket();
        this.inspector.removeSession(this);
    }

    private void closeSocket() {
        try {
            this.socket.close();
        } catch (IOException exception) {
            // The socket is closed either way.
        }
    }
}
