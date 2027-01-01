package org.fogofwarlabs.sc4j.engine.script.inspector;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.script.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.regex.Pattern;

/**
 * Runs the requests of an {@link InspectorSession} to the script machine: evaluates code, calls functions, checks the syntax of code, and reads
 * and releases the remote objects of the session.
 * <p>
 * {@code evaluate} and {@code callFunctionOn} with {@code awaitPromise} are answered when the promise is settled ({@link InspectorPromises}).
 * <p>
 * An evaluation with {@code throwOnSideEffect}, which DevTools sends while text is typed in the console, runs only a name or a chain of
 * property reads, as an inspection; any other text is rejected.
 */
final class InspectorEvaluator {
    private static final @NotNull String NO_OBJECT_MESSAGE = "Could not find object with given id";
    private static final @NotNull String NO_CONTEXT_MESSAGE = "Cannot find context with specified id";
    private static final @NotNull String NO_CALL_FRAME_MESSAGE = "Could not find call frame with given id";

    private static final @NotNull String SET_LAST_RESULT_FUNCTION = "function (value) { this.$_ = value; }";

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
     * Represents console code that returns the result of a request, or {@code null} if the request is answered later.
     */
    @FunctionalInterface
    private interface ConsoleRequest {
        @Nullable Map<String, Object> run(@NotNull ScriptDebugger debugger, @NotNull ScriptDebugValue scope) throws ScriptException;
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
     * Creates the result of an evaluation that did not run, with an error that has a description.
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
     * Checks whether a syntax error is one of an incomplete text: the compiler reached the end of the input, or found the error after the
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

    /**
     * Answers a request that cannot run: an evaluation with an error result, a release with an empty result, anything else with an error.
     *
     * @param request the request
     * @param message the message of the error
     */
    static void answerUnavailable(@NotNull ScriptInspectorRequest request, @NotNull String message) {
        switch (request.getQualifiedMethod()) {
            case "Runtime.evaluate",
                 "Runtime.callFunctionOn",
                 "Debugger.evaluateOnCallFrame" -> request.reply(createRefusalResult("Error: " + message));
            case "Runtime.releaseObject", "Runtime.releaseObjectGroup" -> request.reply(Map.of());
            default -> request.fail(message);
        }
    }


    private final @NotNull ScriptInspector inspector;
    private final @NotNull InspectorObjects objects;

    /**
     * Creates an {@link InspectorEvaluator} instance.
     *
     * @param inspector the inspector
     * @param objects   the remote objects of the session
     */
    InspectorEvaluator(@NotNull ScriptInspector inspector, @NotNull InspectorObjects objects) {
        this.inspector = inspector;
        this.objects   = objects;
    }


    /**
     * Checks whether a text compiles as console code; the error of an incomplete text is the one that DevTools reads as a request for more
     * lines. The check compiles the text without running it, at once on the session's thread: within a pause as a task of the pause, else as
     * one machine call between the calls of the host's thread.
     *
     * @param request the request {@code Runtime.compileScript}
     * @return the result, empty if the text compiles or no target is attached
     */
    @NotNull Map<String, Object> compileScript(@NotNull ScriptInspectorRequest request) {
        String expression = request.getText("expression");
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
     * Runs a request on the host's thread between the calls of the machine or within a pause, and answers it, unless its promise is pending.
     *
     * @param request the request
     * @param target  the attached target
     */
    void run(@NotNull ScriptInspectorRequest request, @NotNull InspectedTarget target) {
        try {
            Map<String, Object> result = switch (request.getQualifiedMethod()) {
                case "Runtime.evaluate" -> this.evaluate(request, target);
                case "Runtime.callFunctionOn" -> this.callFunctionOn(request, target);
                case "Runtime.getProperties" -> this.getProperties(request, target);
                case "Debugger.evaluateOnCallFrame" -> this.evaluateOnCallFrame(request, target);
                case "Runtime.releaseObject" -> {
                    this.objects.release(target, request.getText("objectId"));

                    yield Map.of();
                }
                case "Runtime.releaseObjectGroup" -> {
                    this.objects.releaseGroup(target, request.getText("objectGroup"));

                    yield Map.of();
                }
                default -> {
                    request.failUnknownMethod();

                    yield null;
                }
            };

            if (result != null) {
                request.reply(result);
            }
        } catch (RuntimeException exception) {
            request.fail(exception);
        }
    }

    /**
     * Answers a request whose promise is settled, on the host's thread between the calls of the machine.
     *
     * @param request the request
     * @param target  the attached target
     * @param origin  the group and execution context of the result
     * @param state   the state object of the promise, which is released
     */
    void answerSettled(@NotNull ScriptInspectorRequest request, @NotNull InspectedTarget target,
                       @NotNull InspectorObjects.Origin origin, @NotNull ScriptDebugValue state) {
        try {
            Map<String, Object> result = this.runConsole(target, origin, (debugger, scope) -> {
                return this.createResult(request, target, origin, debugger.callFunction(InspectorPromises.UNWRAP_FUNCTION, state));
            });

            request.reply(Objects.requireNonNull(result));
        } catch (RuntimeException exception) {
            request.fail(exception);
        } finally {
            target.getDebugger().release(state);
        }
    }

    /**
     * Runs {@code Runtime.evaluate}: the expression in the scope of the requested execution context; with the command line API its value
     * becomes {@code $_} of the scope.
     */
    private @Nullable Map<String, Object> evaluate(@NotNull ScriptInspectorRequest request, @NotNull InspectedTarget target) {
        String expression = request.getText("expression");
        InspectedTarget.ExecutionContext context = this.findContext(request, target, "contextId");
        boolean throwOnSideEffect = request.getBoolean("throwOnSideEffect", false);

        if (throwOnSideEffect && !PROPERTY_READS.matcher(expression).matches()) {
            return createRefusalResult(SIDE_EFFECT_DESCRIPTION);
        }

        String group = Objects.requireNonNullElse(request.findText("objectGroup"), "");
        InspectorObjects.Origin origin = new InspectorObjects.Origin(group, context, throwOnSideEffect);
        boolean lastResult = request.getBoolean("includeCommandLineAPI", false) && !throwOnSideEffect;

        return this.runConsole(target, origin, (debugger, scope) -> {
            ScriptDebugResult result = debugger.evaluate(scope, scope, expression);

            if (lastResult && !result.isThrown()) {
                debugger.release(debugger.callFunction(SET_LAST_RESULT_FUNCTION, scope, result.getValue()).getValue());
            }

            return this.createAwaitedResult(request, target, origin, result);
        });
    }

    /**
     * Runs {@code Runtime.callFunctionOn}: a function declaration called on an object by id, or on the console's scope.
     */
    private @Nullable Map<String, Object> callFunctionOn(@NotNull ScriptInspectorRequest request, @NotNull InspectedTarget target) {
        String declaration = request.getText("functionDeclaration");
        String objectId = request.findText("objectId");
        InspectorObjects.Entry thisEntry = objectId == null ? null : this.requireEntry(objectId);
        String group = Objects.requireNonNullElse(request.findText("objectGroup"), "");
        InspectorObjects.Origin origin;

        if (thisEntry != null) {
            origin = new InspectorObjects.Origin(group, thisEntry.getOrigin().getContext(), thisEntry.getOrigin().isInspection());
        } else {
            String idKey = request.getParameters().containsKey("executionContextId") ? "executionContextId" : "contextId";

            origin = new InspectorObjects.Origin(group, this.findContext(request, target, idKey), false);
        }

        if (request.getBoolean("throwOnSideEffect", false)) {
            return createRefusalResult(SIDE_EFFECT_DESCRIPTION);
        }

        List<?> arguments = request.getParameters().get("arguments") instanceof List<?> list ? list : List.of();

        return this.runConsole(target, origin, (debugger, scope) -> {
            List<ScriptDebugValue> temporaries = new ArrayList<>();

            try {
                Object[] values = new Object[arguments.size()];

                for (int index = 0; index < values.length; index++) {
                    values[index] = this.toArgument(debugger, InspectorSession.toObject(arguments.get(index)), temporaries);
                }

                ScriptDebugValue thisValue = thisEntry == null ? scope : thisEntry.getValue();

                return this.createAwaitedResult(request, target, origin, debugger.callFunction(declaration, thisValue, values));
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
    private @NotNull Map<String, Object> getProperties(@NotNull ScriptInspectorRequest request, @NotNull InspectedTarget target) {
        InspectorObjects.Entry entry = this.requireEntry(request.getText("objectId"));
        boolean ownProperties = request.getBoolean("ownProperties", false);
        boolean accessorPropertiesOnly = request.getBoolean("accessorPropertiesOnly", false);
        boolean nonIndexedOnly = request.getBoolean("nonIndexedPropertiesOnly", false);
        boolean preview = request.getBoolean("generatePreview", false);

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
    private @Nullable Map<String, Object> evaluateOnCallFrame(@NotNull ScriptInspectorRequest request, @NotNull InspectedTarget target) {
        ScriptDebugFrame frame = this.inspector.getDebugger().findPausedFrame(request.getText("callFrameId"));
        String expression = request.getText("expression");

        if (frame == null) {
            throw Exceptions.newIllegalArgumentException(NO_CALL_FRAME_MESSAGE);
        }

        if (request.getBoolean("throwOnSideEffect", false) && !PROPERTY_READS.matcher(expression).matches()) {
            return createRefusalResult(SIDE_EFFECT_DESCRIPTION);
        }

        String group = Objects.requireNonNullElse(request.findText("objectGroup"), "");
        InspectorObjects.Origin origin = new InspectorObjects.Origin(group, target.getDefaultContext(), false);

        return this.runConsole(target, origin, (debugger, scope) -> {
            return this.createResult(request, target, origin, debugger.evaluate(frame, expression));
        });
    }

    /**
     * Runs a call of console code in the origin's execution context; an error that ends the call, such as the step limit, becomes the result's
     * exception details.
     */
    private @Nullable Map<String, Object> runConsole(@NotNull InspectedTarget target, @NotNull InspectorObjects.Origin origin,
                                                     @NotNull ConsoleRequest request) {
        ScriptDebugger debugger = target.getDebugger();
        ScriptInspectorContext context = origin.getContext().getContext();

        try {
            return context.run(debugger, origin.isInspection(), scope -> request.run(debugger, scope));
        } catch (ScriptException exception) {
            return createExceptionResult(this.objects.createExceptionDetails(target, exception));
        }
    }

    /**
     * Creates the result of a call as {@link #createResult} does. Returns {@code null} if the call returned a promise and the request has
     * {@code awaitPromise}; {@link #answerSettled} then answers the request.
     */
    private @Nullable Map<String, Object> createAwaitedResult(@NotNull ScriptInspectorRequest request, @NotNull InspectedTarget target,
                                                              @NotNull InspectorObjects.Origin origin, @NotNull ScriptDebugResult result) throws ScriptException {
        ScriptDebugValue promise = result.getValue();

        if (result.isThrown() || promise.getSubtype() != ScriptDebugValue.Subtype.PROMISE || !request.getBoolean("awaitPromise", false)) {
            return this.createResult(request, target, origin, result);
        }

        ScriptDebugger debugger = target.getDebugger();

        try {
            ScriptDebugResult watched = debugger.callFunction(InspectorPromises.WATCH_FUNCTION, promise);

            if (watched.isThrown()) {
                return this.createResult(request, target, origin, watched);
            }

            this.inspector.getPromises().add(request, origin, watched.getValue());

            return null;
        } finally {
            debugger.release(promise);
        }
    }

    /**
     * Creates the result of a call: the value by reference, or as JSON if the request has {@code returnByValue}, or the thrown value with the
     * exception details.
     */
    private @NotNull Map<String, Object> createResult(@NotNull ScriptInspectorRequest request, @NotNull InspectedTarget target,
                                                      @NotNull InspectorObjects.Origin origin, @NotNull ScriptDebugResult result) throws ScriptException {
        if (result.isThrown()) {
            return createExceptionResult(this.objects.createExceptionDetails(target, result.getValue(), origin));
        }

        Map<String, Object> created = new LinkedHashMap<>();

        created.put("result", request.getBoolean("returnByValue", false) ? this.objects.createValueObject(target.getDebugger(), result.getValue())
                                                                         : this.objects.createRemoteObject(target, result.getValue(), origin,
                                                                                                           request.getBoolean("generatePreview", false)));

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

    private @NotNull InspectedTarget.ExecutionContext findContext(@NotNull ScriptInspectorRequest request, @NotNull InspectedTarget target,
                                                                  @NotNull String idKey) {
        int contextId = request.getInt(idKey, -1);
        InspectedTarget.ExecutionContext context = target.findContext(contextId, request.findText("uniqueContextId"));

        if (context == null) {
            throw Exceptions.newIllegalArgumentException(NO_CONTEXT_MESSAGE);
        }

        return context;
    }
}
