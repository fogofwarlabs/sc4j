package org.fogofwarlabs.sc4j.engine.script.console;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.log.LogLevel;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.base.work.WorkScope;
import org.fogofwarlabs.sc4j.engine.script.*;
import org.fogofwarlabs.sc4j.engine.script.inspector.ScriptInspector;
import org.fogofwarlabs.sc4j.engine.script.inspector.ScriptInspectorTarget;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.*;

/**
 * Represents a script machine that runs the code of the clients of a {@link ScriptInspector}. The console is a target of the inspector: a
 * client evaluates code, declares functions and awaits promises in it. {@link ScriptConsoleApi} instances define the host functions of that
 * code.
 * <p>
 * One thread, the owner's thread, opens and closes the console, sends the events, tests the conditions, settles the promises and calls
 * {@link ScriptInspector#runRequests()}. Each machine call blocks that thread until the call returns. The functions of the APIs run on the
 * machine's thread during the call and may read the owner's state. A function must not call a method of the console that runs the machine;
 * {@link #sendEvent} and the settling of a promise throw an {@link IllegalStateException} in that case.
 * <p>
 * An exception of a listener, or an error that ends the call that settles a promise, is sent to the clients as
 * {@code Runtime.exceptionThrown}. If the call for an event exceeds the budget or the memory limit, or traps, the console removes all
 * listeners of the event. Unless a listener itself exceeded the limit, the requests with a pending promise are also answered with the error.
 * They are answered in the same way if the call that settles a promise fails.
 * <p>
 * The state of the machine exists until the console is closed. Declarations with {@code var} and {@code function} are visible to later
 * evaluations and to conditions until an evaluation exceeds the budget or the memory limit; {@code let}, {@code const} and {@code class}
 * declarations are visible only within their evaluation. Properties of {@code globalThis} are not removed when an evaluation exceeds a limit.
 * The state of the machine is not part of a game state.
 */
public final class ScriptConsole implements ScriptInspectorTarget, AutoCloseable {
    private static final @NotNull Logger LOGGER = Logger.of(ScriptConsole.class);

    private static final @NotNull String PRELUDE_FILE_NAME = "sc4j:console.js";
    private static final @NotNull String PRELUDE_RESOURCE = "console.js";

    /**
     * The host namespaces of the prelude. They have the names of the global objects that the prelude defines, so that no API has a namespace of
     * these names.
     */
    private static final @NotNull String CONSOLE_NAMESPACE = "console";
    private static final @NotNull String EVENTS_NAMESPACE = "sc4j";

    private static final long SEED = 1;

    private static final @NotNull String SEND_EVENT = "sc4j.sendEvent";
    private static final @NotNull String REMOVE_LISTENERS = "sc4j.removeListeners";
    private static final @NotNull String TEST_CONDITION = "sc4j.testCondition";
    private static final @NotNull String REMOVE_CONDITION = "sc4j.removeCondition";
    private static final @NotNull String SETTLE = "sc4j.settle";

    private static final @NotNull String ADD_CONDITION_FUNCTION = "function (condition) { return sc4j.addCondition(condition); }";

    /**
     * Opens a console: starts the script runtime, installs the functions and preludes of the APIs and attaches the console to the inspector. The
     * server of the inspector must be running.
     *
     * @param name      the name of the console, used as the name of the inspector target
     * @param work      the work scope of the script runtime
     * @param inspector the inspector
     * @param apis      the APIs, in the order of their definitions
     * @return the created {@link ScriptConsole} instance
     * @throws IOException              if the script runtime cannot be opened
     * @throws ScriptException          if a prelude fails; the message names its file
     * @throws IllegalArgumentException if two APIs create a namespace or add a prelude of the same name
     * @throws IllegalStateException    if the server of the inspector does not run
     */
    public static @NotNull ScriptConsole open(@NotNull String name,
                                              @NotNull WorkScope work,
                                              @NotNull ScriptInspector inspector,
                                              @NotNull List<? extends ScriptConsoleApi> apis) throws IOException, ScriptException {
        if (!inspector.isRunning()) {
            throw Exceptions.newIllegalStateException("The server of the inspector {0} does not run.", inspector.getName());
        }

        ScriptRuntime runtime = ScriptRuntime.open(work);

        try {
            return new ScriptConsole(name, inspector, runtime, apis);
        } catch (ScriptException | RuntimeException exception) {
            runtime.close();

            throw exception;
        }
    }

    private static @NotNull ScriptMachine createMachine(@NotNull ScriptRuntime runtime, @NotNull ScriptConsoleDefinition definition) {
        ScriptMachine created = runtime.createMachine(new ScriptMachineSettings.Builder(SEED).setMemoryLimit(definition.getMemoryLimit())
                                                                                             .setClock(System::currentTimeMillis)
                                                                                             .setDebuggable(true)
                                                                                             .build());

        created.setBudget(definition.getBudget());

        return created;
    }


    private final @NotNull String name;
    private final @NotNull ScriptInspector inspector;

    private final @NotNull ScriptConsoleDefinition definition;

    private final @NotNull ScriptRuntime runtime;
    private final @NotNull ScriptMachine machine;
    private final @NotNull ScriptDebugger debugger;

    /**
     * The names of the events that had a listener when they were last sent, or got one since. {@link #sendEvent} removes the name before the
     * machine call and adds it again if listeners remain.
     */
    private final @NotNull Set<@NotNull String> listenedEvents;

    private final @NotNull Set<@NotNull Integer> conditionIds;
    private int nextConditionId;

    private int nextPromiseId;

    private boolean closed;

    private ScriptConsole(@NotNull String name, @NotNull ScriptInspector inspector,
                          @NotNull ScriptRuntime runtime, @NotNull List<? extends ScriptConsoleApi> apis) throws ScriptException {
        this.name      = name;
        this.inspector = inspector;

        this.definition = new ScriptConsoleDefinition(this::createStart);

        this.definePrelude();

        for (ScriptConsoleApi api : apis) {
            api.define(this.definition);
        }

        this.runtime  = runtime;
        this.machine  = createMachine(runtime, this.definition);
        this.debugger = Objects.requireNonNull(this.machine.findDebugger());

        this.listenedEvents = new HashSet<>();

        this.conditionIds    = new HashSet<>();
        this.nextConditionId = 1;

        this.nextPromiseId = 1;

        this.closed = false;

        try {
            this.debugger.setSkippedFiles(this.definition::isHostFile);
            this.definition.install(this.machine);
        } catch (ScriptException | RuntimeException exception) {
            this.machine.close();

            throw exception;
        }

        this.inspector.attach(this);
    }

    /**
     * @return the name of the target, the title of its entry in the discovery list of DevTools
     */
    @Override
    public @NotNull String getName() {
        return this.name;
    }

    /**
     * @return the debugger of the machine
     */
    @Override
    public @NotNull ScriptDebugger getDebugger() {
        return this.debugger;
    }

    /**
     * @return an empty map; the code of the clients has no script files
     */
    @Override
    public @NotNull Map<String, String> getSources() {
        return Map.of();
    }

    /**
     * Checks whether a file belongs to the host's own code.
     *
     * @param fileName the file name, as the machine evaluated the file
     * @return {@code true} if the file is of the host's own code, {@code false} otherwise
     */
    @Override
    public boolean isHostFile(@NotNull String fileName) {
        return this.definition.isHostFile(fileName);
    }

    /**
     * Checks whether an event may have listeners.
     *
     * @param event the name of the event
     * @return {@code true} if the event had a listener when it was last sent or got one since, {@code false} otherwise
     */
    public boolean isListened(@NotNull String event) {
        return this.listenedEvents.contains(event);
    }


    /**
     * Calls the listeners of an event. An exception of a listener is sent to the clients and the remaining listeners run. Does nothing if the
     * event has no listener or the console is closed.
     *
     * @param event  the name of the event
     * @param values the arguments of the listeners, plain values of {@link ScriptMachine}
     * @throws IllegalArgumentException if a value is no plain value
     * @throws IllegalStateException    if a host function of the console calls this method
     */
    public void sendEvent(@NotNull String event, @Nullable Object @NotNull ... values) {
        this.checkNoFunction();

        if (this.closed || !this.listenedEvents.contains(event)) {
            return;
        }

        Object[] arguments = new Object[values.length + 1];

        arguments[0] = event;
        System.arraycopy(values, 0, arguments, 1, values.length);

        this.listenedEvents.remove(event);

        try {
            // The count excludes listeners that pending jobs add after the listeners ran; sc4j.reportListened adds their event.
            if (!(this.machine.call(SEND_EVENT, arguments) instanceof Integer count) || count != 0) {
                this.listenedEvents.add(event);
            }
        } catch (IllegalArgumentException exception) {
            this.listenedEvents.add(event);

            throw exception;
        } catch (ScriptException exception) {
            this.report(exception);
            this.removeListeners(event, exception);
        }
    }

    /**
     * Removes the listeners of an event whose sending failed.
     */
    private void removeListeners(@NotNull String event, @NotNull ScriptException failure) {
        this.listenedEvents.remove(event);

        try {
            if (!Boolean.TRUE.equals(this.machine.call(REMOVE_LISTENERS, event))) {
                this.inspector.failAwaited(this, failure);
            }
        } catch (ScriptException exception) {
            this.report(exception);
            this.inspector.failAwaited(this, exception);
        }

        String message = Exceptions.format("The listeners of the event {0} were removed: the call for the event exceeded a limit or trapped.", event);

        LOGGER.warning("SCRIPT CONSOLE: {0}", message);
        this.inspector.sendConsoleMessage(this, LogLevel.WARNING, message);
    }

    private void report(@NotNull ScriptException exception) {
        this.inspector.sendException(this, String.valueOf(exception.getMessage()), exception.findScriptStack());
    }

    /**
     * Creates a {@link ScriptConsoleCondition} instance from an expression. The expression can use the names that the code of the clients
     * declared.
     *
     * @param expression the expression
     * @return the created {@link ScriptConsoleCondition} instance
     * @throws ScriptException       if the expression does not compile or the memory runs out
     * @throws IllegalStateException if the console is closed
     */
    public @NotNull ScriptConsoleCondition createCondition(@NotNull String expression) throws ScriptException {
        ScriptDebugValue scope = this.debugger.getGlobalObject();
        ScriptDebugValue condition = null;

        try {
            condition = this.takeValue(this.debugger.evaluate(scope, scope, "(() => (" + expression + "\n))"));

            ScriptDebugValue id = this.takeValue(this.debugger.callFunction(ADD_CONDITION_FUNCTION, null, condition));

            return new ScriptConsoleCondition(this, ((Number) Objects.requireNonNull(id.findPrimitive())).intValue());
        } finally {
            if (condition != null) {
                this.debugger.release(condition);
            }

            this.debugger.release(scope);
        }
    }

    /**
     * Returns the value of a result. If the result is a thrown value, releases it and throws a {@link ScriptException} with the first line of
     * its description.
     */
    private @NotNull ScriptDebugValue takeValue(@NotNull ScriptDebugResult result) throws ScriptException {
        ScriptDebugValue value = result.getValue();

        if (result.isThrown()) {
            this.debugger.release(value);

            throw new ScriptException(value.getDescription().lines().findFirst().orElse(""));
        }

        return value;
    }

    /**
     * Finds a condition that {@code sc4j.addCondition} added.
     *
     * @param conditionId the id that {@code sc4j.addCondition} returned
     * @return the condition, or {@code null} if no condition has the id
     */
    @Nullable ScriptConsoleCondition findCondition(int conditionId) {
        return this.conditionIds.contains(conditionId) ? new ScriptConsoleCondition(this, conditionId) : null;
    }

    /**
     * Tests a condition.
     *
     * @param conditionId the id of the condition
     * @return {@code true} if the condition returns a truthy value, {@code false} otherwise
     * @throws ScriptException       if the condition throws, runs out of memory or budget, returns a promise or was removed
     * @throws IllegalStateException if the console is closed
     */
    boolean testCondition(int conditionId) throws ScriptException {
        return Boolean.TRUE.equals(this.machine.call(TEST_CONDITION, conditionId));
    }

    /**
     * Removes a condition; does nothing if the console is closed.
     *
     * @param conditionId the id of the condition
     */
    void removeCondition(int conditionId) {
        if (this.closed) {
            return;
        }

        this.conditionIds.remove(conditionId);

        try {
            this.machine.call(REMOVE_CONDITION, conditionId);
        } catch (ScriptException exception) {
            this.report(exception);
        }
    }

    /**
     * Resolves or rejects a promise and runs the script jobs that depend on it.
     *
     * @param promiseId the id of the promise
     * @param failed    whether the promise is rejected
     * @param value     the value, or the message of the error
     * @throws IllegalArgumentException if the value is no plain value
     * @throws IllegalStateException    if a host function of the console calls this method
     */
    void settle(int promiseId, boolean failed, @Nullable Object value) {
        this.checkNoFunction();

        if (this.closed) {
            return;
        }

        try {
            this.machine.call(SETTLE, promiseId, failed, value);
        } catch (ScriptException exception) {
            this.report(exception);
            this.inspector.failAwaited(this, exception);
        }
    }

    private void checkNoFunction() {
        if (this.machine.isRunningHostFunction()) {
            throw Exceptions.newIllegalStateException("A host function of the console {0} runs.", this.name);
        }
    }

    /**
     * Adds the prelude of the console and its host functions, before those of the APIs.
     */
    private void definePrelude() {
        this.definition.createHostNamespace(CONSOLE_NAMESPACE)
                       .defineFunction("writeLine", 2, call -> {
                           this.inspector.sendConsoleMessage(this, Objects.requireNonNull(LogLevel.parse(call.getString(0))), call.getString(1));

                           return null;
                       })
                       .defineFunction("reportError", 2, call -> {
                           this.inspector.sendException(this, call.getString(0), call.isNull(1) ? null : call.getString(1));

                           return null;
                       });
        this.definition.createHostNamespace(EVENTS_NAMESPACE)
                       .defineFunction("reportListened", 1, call -> {
                           this.listenedEvents.add(call.getString(0));

                           return null;
                       })
                       .defineFunction("createConditionId", 0, call -> {
                           int id = this.nextConditionId++;

                           this.conditionIds.add(id);

                           return id;
                       })
                       .defineFunction("getPromiseFunctions", 0, call -> this.definition.getPromiseFunctions());
        this.definition.addPrelude(PRELUDE_FILE_NAME, ScriptConsole.class, PRELUDE_RESOURCE);
    }

    /**
     * Creates a {@link ScriptFunction} instance that starts an operation and returns the id of its promise.
     *
     * @param operation the operation
     * @return the created {@link ScriptFunction} instance
     */
    private @NotNull ScriptFunction createStart(@NotNull ScriptConsoleOperation operation) {
        return call -> {
            int id = this.nextPromiseId++;

            operation.start(new ScriptConsoleCall(this, call), new ScriptConsolePromise(this, id));

            return id;
        };
    }


    /**
     * Detaches the console from the inspector and closes the script machine and the script runtime. Does nothing if the console is closed.
     */
    @Override
    public void close() {
        if (this.closed) {
            return;
        }

        this.closed = true;

        this.inspector.detach(this);
        this.machine.close();
        this.runtime.close();
    }
}
