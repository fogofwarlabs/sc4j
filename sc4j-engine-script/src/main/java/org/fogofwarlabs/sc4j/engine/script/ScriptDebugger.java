package org.fogofwarlabs.sc4j.engine.script;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.script.wasmtime.WasmtimeLibrary;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Predicate;

/**
 * Debugs the scripts of a debuggable machine ({@link ScriptMachine#findDebugger()}): breakpoints on lines of script files, steps, pauses at
 * {@code debugger} statements, at thrown errors and on request, and the frames, scopes, properties and evaluations of the paused code.
 * <p>
 * Positions: the code pauses when it starts to run a new line of a function, or the same line again after a jump back, and a breakpoint, a
 * step or a pause request applies there. A step into pauses at the next position; a step over at the next position of the paused frame or of
 * a caller; a step out at the next position of a caller. A step ends with the call from outside it runs in. Thrown errors pause at the
 * frame that throws ({@link ExceptionPause#ALL}) or at the last script frame that an error leaves without a catch
 * ({@link ExceptionPause#UNCAUGHT}); errors that no catch of a script stops (budget, lack of memory) never pause. The functions of skipped
 * files ({@link #setSkippedFiles}) and of code compiled by {@code eval} or by the debugger itself (file {@value #EVAL_FILE_NAME}) never
 * pause and are left out of the paused frames.
 * <p>
 * Threads: every method may be called from any thread. A pause blocks the machine's thread inside the paused call until {@link #resume()} or a
 * step ends it; the inspection and evaluation methods then run within the pause. Outside a pause they run as calls of the machine, which wait
 * for a running call to end or to pause; {@link #runInPause} runs a whole operation within a lasting pause. The settings take effect when
 * the next call from outside starts, at the next step check of a running call (every 10,000 steps) or at once within a pause; so does
 * {@link #requestPause()}.
 * <p>
 * Budget: a call within a pause has a step count and a hard fuel limit of its own and leaves the pending jobs; the paused call has the same
 * steps and fuel after the pause as before it. A call within a pause that traps traps the paused call.
 * <p>
 * Values: the debugger holds the objects of the values it returns until they are released ({@link #release}, {@link #releaseAll()}); a restored
 * snapshot or a recovery from a trap replaces the script state and drops them.
 */
public final class ScriptDebugger {
    /**
     * The file name of code that {@code eval} compiles, which the debugger skips.
     */
    public static final @NotNull String EVAL_FILE_NAME = "<input>";

    /**
     * The line that {@link #findBreakpointLine} finds when no code pauses at or after a line.
     */
    public static final int NO_LINE = -1;

    private static final @NotNull String HELPER_FILE_NAME = "<debugger>";
    private static final @NotNull String HELPER_RESOURCE = "debugger.js";

    private static final int STEP_NONE = 0;
    private static final int STEP_INTO = 1;
    private static final int STEP_OVER = 2;
    private static final int STEP_OUT = 3;
    private static final int STEP_PAUSE = 4;
    private static final int STILL_PAUSED = -1;

    private static final int SCOPE_LOCAL = 0;
    private static final int SCOPE_CLOSURE = 1;
    private static final int SCOPE_THIS = 2;

    private static final int SKIPPED = 1;
    private static final int NOT_SKIPPED = 0;

    private static final int NO_SETTINGS = -1;

    private static final int FIND_LINE_FAILED = -2;

    private static final @NotNull String TYPE_KEY = "type";
    private static final @NotNull String VALUE_KEY = "value";
    private static final @NotNull String DESCRIPTION_KEY = "description";
    private static final @NotNull String CLASS_NAME_KEY = "className";
    private static final @NotNull String SUBTYPE_KEY = "subtype";
    private static final @NotNull String LENGTH_KEY = "length";
    private static final @NotNull String NAME_KEY = "name";

    /**
     * The thrown errors that pause the code.
     */
    public enum ExceptionPause {
        /**
         * No error pauses.
         */
        NONE(0),
        /**
         * An error pauses at the last script frame that it leaves without a catch.
         */
        UNCAUGHT(1),
        /**
         * Every error pauses at the frame that throws it.
         */
        ALL(2);

        private final int code;

        ExceptionPause(int code) {
            this.code = code;
        }

        /**
         * @return the code of the errors in the debug build, one of the {@code SC4J_EXCEPTIONS} constants of {@code sc4j-debugger.c}
         */
        int getCode() {
            return this.code;
        }
    }

    /**
     * Represents an operation of the debugger on the machine's thread.
     *
     * @param <T> the type of the result
     */
    @FunctionalInterface
    private interface DebugOperation<T> {
        @Nullable T run() throws ScriptException;
    }

    /**
     * Holds an operation that either the pause loop or the machine's executor runs, whichever claims it first.
     *
     * @param <T> the type of the result
     */
    private static final class DebugTask<T> {
        private final @NotNull DebugOperation<T> operation;
        private final boolean pauseOnly;

        private final @NotNull AtomicBoolean claimed;
        private final @NotNull CompletableFuture<T> result;

        private DebugTask(@NotNull DebugOperation<T> operation, boolean pauseOnly) {
            this.operation = operation;
            this.pauseOnly = pauseOnly;

            this.claimed = new AtomicBoolean();
            this.result  = new CompletableFuture<>();
        }

        private boolean claim() {
            return this.claimed.compareAndSet(false, true);
        }

        /**
         * Completes a task that only a pause runs without running it, when the pause ended before it.
         */
        private void skip() {
            if (this.claim()) {
                this.result.complete(null);
            }
        }

        private void run() {
            try {
                this.result.complete(this.operation.run());
            } catch (ScriptException | RuntimeException | Error failure) {
                this.result.completeExceptionally(failure);
            }
        }

        /**
         * Waits for the result, also when the waiting thread is interrupted, whose interrupt it keeps.
         */
        private @Nullable T await() throws ScriptException {
            boolean interrupted = false;

            try {
                while (true) {
                    try {
                        return this.result.get();
                    } catch (InterruptedException exception) {
                        interrupted = true;
                    }
                }
            } catch (ExecutionException exception) {
                Throwable cause = exception.getCause();

                if (cause instanceof ScriptException scriptException) {
                    throw scriptException;
                }

                if (cause instanceof RuntimeException runtimeException) {
                    throw runtimeException;
                }

                throw (Error) cause;
            } finally {
                if (interrupted) {
                    Thread.currentThread().interrupt();
                }
            }
        }
    }

    private static @NotNull String readHelperSource() {
        try (InputStream input = ScriptDebugger.class.getResourceAsStream(HELPER_RESOURCE)) {
            if (input == null) {
                throw Exceptions.newIllegalStateException("The resource {0} is missing", HELPER_RESOURCE);
            }

            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException exception) {
            throw Exceptions.newIllegalStateException(exception, "The resource {0} cannot be read", HELPER_RESOURCE);
        }
    }

    private static @NotNull ScriptDebugValue.Type findType(@Nullable Object name) {
        return switch (String.valueOf(name)) {
            case "null" -> ScriptDebugValue.Type.NULL;
            case "boolean" -> ScriptDebugValue.Type.BOOLEAN;
            case "number" -> ScriptDebugValue.Type.NUMBER;
            case "bigint" -> ScriptDebugValue.Type.BIG_INT;
            case "string" -> ScriptDebugValue.Type.STRING;
            case "symbol" -> ScriptDebugValue.Type.SYMBOL;
            case "object" -> ScriptDebugValue.Type.OBJECT;
            case "function" -> ScriptDebugValue.Type.FUNCTION;
            default -> ScriptDebugValue.Type.UNDEFINED;
        };
    }

    private static @NotNull String readText(@NotNull Map<?, ?> map, @NotNull String key) {
        Object value = map.get(key);

        return value instanceof String text ? text : "";
    }

    private static boolean readFlag(@NotNull Map<?, ?> map, @NotNull String key) {
        return Boolean.TRUE.equals(map.get(key));
    }

    private static int readNumber(@NotNull Map<?, ?> map, @NotNull String key, int fallback) {
        return map.get(key) instanceof Number number ? number.intValue() : fallback;
    }


    private final @NotNull ScriptMachine machine;

    private final @NotNull Object settingsLock;

    private volatile @Nullable ScriptDebugListener listener;
    private volatile @NotNull Predicate<String> skippedFiles;

    private boolean enabled;
    private boolean breakpointsActive;
    private @NotNull ExceptionPause exceptionPause;

    private final @NotNull List<@NotNull ScriptBreakpoint> breakpoints;
    private int nextBreakpointId;

    private int settingsVersion;
    private volatile boolean pauseRequested;

    private int appliedVersion;
    private @NotNull List<@NotNull ScriptBreakpoint> appliedBreakpoints;
    private int armedStep;

    private long helper;
    private int epoch;
    private final @NotNull Set<@NotNull ScriptDebugValue> values;

    private final @NotNull Object pauseLock;
    private final @NotNull BlockingQueue<@NotNull DebugTask<?>> tasks;
    private volatile @Nullable ScriptPause pause;
    private boolean paused;
    private int resumeStep;
    private volatile boolean aborted;

    /**
     * Creates a {@link ScriptDebugger} instance for a debuggable machine: disabled, without breakpoints, skipping no file.
     *
     * @param machine the machine
     */
    ScriptDebugger(@NotNull ScriptMachine machine) {
        this.machine = machine;

        this.settingsLock = new Object();

        this.listener     = null;
        this.skippedFiles = fileName -> false;

        this.enabled           = false;
        this.breakpointsActive = true;
        this.exceptionPause    = ExceptionPause.NONE;

        this.breakpoints      = new ArrayList<>();
        this.nextBreakpointId = 1;

        this.settingsVersion = 0;
        this.pauseRequested  = false;

        this.appliedVersion     = NO_SETTINGS;
        this.appliedBreakpoints = List.of();
        this.armedStep          = STEP_NONE;

        this.helper = ScriptValueUtils.UNDEFINED;
        this.epoch  = 0;
        this.values = Collections.newSetFromMap(new IdentityHashMap<>());

        this.pauseLock  = new Object();
        this.tasks      = new LinkedBlockingQueue<>();
        this.pause      = null;
        this.paused     = false;
        this.resumeStep = STILL_PAUSED;
        this.aborted    = false;
    }

    /**
     * @return the machine that the debugger debugs
     */
    public @NotNull ScriptMachine getMachine() {
        return this.machine;
    }

    /**
     * Sets the listener of the pauses.
     *
     * @param listener the listener, or {@code null} for none
     */
    public void setListener(@Nullable ScriptDebugListener listener) {
        this.listener = listener;
    }

    /**
     * Sets the files whose functions never pause and are left out of the paused frames. The machine asks the filter once per function and
     * change of the settings, on its own thread.
     *
     * @param skippedFiles the filter of file names, {@code true} for a skipped file
     */
    public void setSkippedFiles(@NotNull Predicate<String> skippedFiles) {
        this.skippedFiles = skippedFiles;

        this.changeSettings();
    }

    /**
     * @return {@code true} if breakpoints, steps, {@code debugger} statements, thrown errors and pause requests pause the code, {@code false}
     *         otherwise
     */
    public boolean isEnabled() {
        synchronized (this.settingsLock) {
            return this.enabled;
        }
    }

    /**
     * Enables or disables the debugger; a disabled debugger never pauses.
     *
     * @param enabled {@code true} to enable the debugger
     */
    public void setEnabled(boolean enabled) {
        synchronized (this.settingsLock) {
            this.enabled = enabled;
        }

        this.changeSettings();
    }

    /**
     * @return the breakpoints, in the order they were added
     */
    public @NotNull List<@NotNull ScriptBreakpoint> getBreakpoints() {
        synchronized (this.settingsLock) {
            return List.copyOf(this.breakpoints);
        }
    }

    /**
     * Adds a breakpoint on a line of a script file.
     *
     * @param fileName the file name of the script, as the machine evaluated it
     * @param line     the line, from 1
     * @return the created {@link ScriptBreakpoint} instance
     * @throws IllegalArgumentException if the line is not positive
     */
    public @NotNull ScriptBreakpoint addBreakpoint(@NotNull String fileName, int line) {
        if (line < 1) {
            throw Exceptions.newIllegalArgumentException("The line {0} is not positive", line);
        }

        ScriptBreakpoint breakpoint;

        synchronized (this.settingsLock) {
            breakpoint = new ScriptBreakpoint(this.nextBreakpointId++, fileName, line);

            this.breakpoints.add(breakpoint);
        }

        this.changeSettings();

        return breakpoint;
    }

    /**
     * Removes a breakpoint; one that the debugger does not have is ignored.
     *
     * @param breakpoint the breakpoint
     */
    public void removeBreakpoint(@NotNull ScriptBreakpoint breakpoint) {
        synchronized (this.settingsLock) {
            if (!this.breakpoints.remove(breakpoint)) {
                return;
            }
        }

        this.changeSettings();
    }

    /**
     * Sets whether the breakpoints pause the code; inactive ones stay.
     *
     * @param active {@code true} if the breakpoints pause the code
     */
    public void setBreakpointsActive(boolean active) {
        synchronized (this.settingsLock) {
            this.breakpointsActive = active;
        }

        this.changeSettings();
    }

    /**
     * Sets which thrown errors pause the code.
     *
     * @param exceptionPause the errors that pause
     */
    public void setExceptionPause(@NotNull ExceptionPause exceptionPause) {
        synchronized (this.settingsLock) {
            this.exceptionPause = exceptionPause;
        }

        this.changeSettings();
    }

    /**
     * Requests a pause at the next position of the running code, or of the next call from outside if none runs.
     */
    public void requestPause() {
        this.pauseRequested = true;
    }

    /**
     * Finds the pause that lasts.
     *
     * @return the pause, or {@code null} if the code is not paused
     */
    public @Nullable ScriptPause findPause() {
        return this.pause;
    }

    /**
     * @return {@code true} if the code is paused, {@code false} otherwise
     */
    public boolean isPaused() {
        return this.pause != null;
    }

    /**
     * Resumes the paused code; does nothing if the code is not paused.
     */
    public void resume() {
        this.resumeWith(STEP_NONE);
    }

    /**
     * Resumes the paused code until the next position; does nothing if the code is not paused.
     */
    public void stepInto() {
        this.resumeWith(STEP_INTO);
    }

    /**
     * Resumes the paused code until the next position of the paused frame or of a caller; does nothing if the code is not paused.
     */
    public void stepOver() {
        this.resumeWith(STEP_OVER);
    }

    /**
     * Resumes the paused code until the next position of a caller of the paused frame; does nothing if the code is not paused.
     */
    public void stepOut() {
        this.resumeWith(STEP_OUT);
    }

    /**
     * Runs an operation on the machine's thread within the lasting pause, where it operates the debugger at once, and waits for it.
     *
     * @param operation the operation
     * @return {@code true} if the operation ran, {@code false} if the code is not paused or resumed before the operation could run
     */
    public boolean runInPause(@NotNull Runnable operation) {
        ScriptPause target = this.pause;

        return target != null && this.runInPause(target, operation);
    }

    /**
     * Lists the scopes of a paused frame: its local variables, its closure variables and the global object, each as an object. The local and
     * closure objects are copies; {@link #evaluate(ScriptDebugFrame, String)} changes the variables themselves. Of the variables that share a
     * name, as block variables of a function do, an object shows the last one in the function that has a value.
     *
     * @param frame the frame
     * @return the scopes, innermost first
     * @throws ScriptException       if the memory or the budget runs out
     * @throws IllegalStateException if the frame's pause ended or the machine is closed
     */
    public @NotNull List<@NotNull ScriptDebugScope> getScopes(@NotNull ScriptDebugFrame frame) throws ScriptException {
        return Objects.requireNonNull(this.run(() -> {
            this.checkFrame(frame);

            return this.call(() -> {
                ScriptDebugExports exports = this.machine.getDebugExports();
                ScriptDebugValue local = this.createValue(this.machine.checkResult(exports.getScope.call(frame.getId(), SCOPE_LOCAL)));
                ScriptDebugValue closure = this.createValue(this.machine.checkResult(exports.getScope.call(frame.getId(), SCOPE_CLOSURE)));
                ScriptDebugValue global = this.createValue(this.machine.getGlobalValue());

                return List.of(new ScriptDebugScope(ScriptDebugScope.Type.LOCAL, local),
                               new ScriptDebugScope(ScriptDebugScope.Type.CLOSURE, closure),
                               new ScriptDebugScope(ScriptDebugScope.Type.GLOBAL, global));
            });
        }));
    }

    /**
     * Reads the {@code this} value of a paused frame.
     *
     * @param frame the frame
     * @return the value
     * @throws ScriptException       if the memory or the budget runs out
     * @throws IllegalStateException if the frame's pause ended or the machine is closed
     */
    public @NotNull ScriptDebugValue getThis(@NotNull ScriptDebugFrame frame) throws ScriptException {
        return Objects.requireNonNull(this.run(() -> {
            this.checkFrame(frame);

            return this.call(() -> {
                long thisValue = this.machine.checkResult(this.machine.getDebugExports().getScope.call(frame.getId(), SCOPE_THIS));

                return this.createValue(thisValue);
            });
        }));
    }

    /**
     * Evaluates code in the scopes of a paused frame, with the frame's {@code this} value: the code reads and assigns the frame's variables
     * (constants stay), its closure variables and the globals. Declarations of the code stay in it. The variables that the code assigned a new
     * value are written back, of the variables that share a name the one that {@link #getScopes} shows; the others keep their values, also
     * those that a function the code called changed.
     *
     * @param frame  the frame
     * @param source the code
     * @return the value of the code, or the value it threw
     * @throws ScriptException       if the memory or the budget runs out
     * @throws IllegalStateException if the frame's pause ended or the machine is closed
     */
    public @NotNull ScriptDebugResult evaluate(@NotNull ScriptDebugFrame frame, @NotNull String source) throws ScriptException {
        return Objects.requireNonNull(this.run(() -> {
            this.checkFrame(frame);

            return this.call(() -> this.evaluateInFrame(frame, source));
        }));
    }

    /**
     * Evaluates code as global code: its declarations become globals.
     *
     * @param source the code
     * @return the value of the code, or the value it threw
     * @throws ScriptException       if the memory or the budget runs out
     * @throws IllegalStateException if the machine is closed or waits for a restored snapshot
     */
    public @NotNull ScriptDebugResult evaluate(@NotNull String source) throws ScriptException {
        return Objects.requireNonNull(this.run(() -> this.call(() -> this.callHelperForResult("evaluateGlobal", source))));
    }

    /**
     * Evaluates code in a scope object, a console: names resolve in the scope, then in the code's earlier declarations, then in the global
     * object. The declarations of the code stay for the later code of the same scope until code of the scope runs out of memory or budget; an
     * assignment to a name that none of them has defines it on the scope. Code of a scope whose earlier code is paused throws an error.
     * <p>
     * Reading a name that does not exist throws a {@code ReferenceError}. {@code typeof} of such a name returns {@code "undefined"} if the scope is
     * the global object ({@link #getGlobalObject}); in any other scope it throws a {@code ReferenceError}.
     *
     * @param scope     the scope object
     * @param thisValue the {@code this} value of the code, or {@code null} for {@code undefined}
     * @param source    the code
     * @return the value of the code, or the value it threw
     * @throws ScriptException          if the memory or the budget runs out
     * @throws IllegalArgumentException if the scope is no object or a value is released
     * @throws IllegalStateException    if the machine is closed or waits for a restored snapshot
     */
    public @NotNull ScriptDebugResult evaluate(@NotNull ScriptDebugValue scope, @Nullable ScriptDebugValue thisValue, @NotNull String source) throws ScriptException {
        if (!scope.isObject()) {
            throw Exceptions.newIllegalArgumentException("The scope is no object");
        }

        return Objects.requireNonNull(this.run(() -> this.call(() -> this.callHelperForResult("evaluateConsole", scope, thisValue, source))));
    }

    /**
     * Finds the line where a breakpoint on a line of a script file pauses: the first line at or after it with code of a function of the file
     * that the script state holds and whose lines reach over the line. Code that is gone, such as the top level of a script after it ran, has
     * no such line.
     *
     * @param fileName the file name of the script, as the machine evaluated it
     * @param line     the line, from 1
     * @return the line, or {@link #NO_LINE} if no code of the file pauses there
     * @throws ScriptException          if the memory runs out
     * @throws IllegalArgumentException if the line is not positive
     * @throws IllegalStateException    if the machine is closed or waits for a restored snapshot
     */
    public int findBreakpointLine(@NotNull String fileName, int line) throws ScriptException {
        if (line < 1) {
            throw Exceptions.newIllegalArgumentException("The line {0} is not positive", line);
        }

        byte[] name = fileName.getBytes(StandardCharsets.UTF_8);

        return Objects.requireNonNull(this.run(() -> this.call(() -> {
            long address = this.machine.writeMemoryText(name);
            long found;

            try {
                found = this.machine.getDebugExports().findLine.call(address, name.length, line);
            } finally {
                this.machine.freeMemory(address);
            }

            if (found == FIND_LINE_FAILED) {
                throw this.machine.takeScriptException();
            }

            return (int) found;
        })));
    }

    /**
     * Calls a function declaration, compiled as global code, with a {@code this} value and arguments.
     *
     * @param declaration the text of a function expression
     * @param thisValue   the {@code this} value, or {@code null} for {@code undefined}
     * @param arguments   the arguments: values of this debugger, or host values as {@link ScriptMachine#call} takes them
     * @return the result of the function, or the value it or the compilation threw
     * @throws ScriptException          if the memory or the budget runs out
     * @throws IllegalArgumentException if an argument is a released value or a value that scripts do not accept
     * @throws IllegalStateException    if the machine is closed or waits for a restored snapshot
     */
    public @NotNull ScriptDebugResult callFunction(@NotNull String declaration, @Nullable ScriptDebugValue thisValue,
                                                   @Nullable Object @NotNull ... arguments) throws ScriptException {
        Object[] helperArguments = new Object[arguments.length + 2];

        helperArguments[0] = declaration;
        helperArguments[1] = thisValue;

        System.arraycopy(arguments, 0, helperArguments, 2, arguments.length);

        return Objects.requireNonNull(this.run(() -> this.call(() -> this.callHelperForResult("callFunction", helperArguments))));
    }

    /**
     * Lists the properties of an object without calling its getters: its own ones, then, unless {@code ownOnly}, those of its prototypes that
     * no nearer object has.
     *
     * @param object  the object
     * @param ownOnly {@code true} to list the own properties only
     * @return the properties, in the order of their objects and keys
     * @throws ScriptException          if the memory or the budget runs out or a proxy trap throws
     * @throws IllegalArgumentException if the value is no object or is released
     * @throws IllegalStateException    if the machine is closed or waits for a restored snapshot
     */
    public @NotNull List<@NotNull ScriptDebugProperty> getProperties(@NotNull ScriptDebugValue object, boolean ownOnly) throws ScriptException {
        if (!object.isObject()) {
            throw Exceptions.newIllegalArgumentException("The value is no object");
        }

        return Objects.requireNonNull(this.run(() -> this.call(() -> this.listProperties(object, ownOnly))));
    }

    /**
     * Finds the prototype of an object.
     *
     * @param object the object
     * @return the prototype, or {@code null} if the object has none
     * @throws ScriptException          if the memory or the budget runs out or a proxy trap throws
     * @throws IllegalArgumentException if the value is no object or is released
     * @throws IllegalStateException    if the machine is closed or waits for a restored snapshot
     */
    public @Nullable ScriptDebugValue findPrototype(@NotNull ScriptDebugValue object) throws ScriptException {
        if (!object.isObject()) {
            throw Exceptions.newIllegalArgumentException("The value is no object");
        }

        return this.run(() -> this.call(() -> {
            ScriptDebugValue prototype = this.createValue(this.callHelper("findPrototype", object));

            return prototype.getType() == ScriptDebugValue.Type.NULL ? null : prototype;
        }));
    }

    /**
     * Reads the global object.
     *
     * @return the global object
     * @throws ScriptException       if the memory or the budget runs out
     * @throws IllegalStateException if the machine is closed or waits for a restored snapshot
     */
    public @NotNull ScriptDebugValue getGlobalObject() throws ScriptException {
        return Objects.requireNonNull(this.run(() -> this.call(() -> this.createValue(this.machine.getGlobalValue()))));
    }

    /**
     * Reads a value as a plain value by the value rule of {@link ScriptMachine} ({@link ScriptCall#findPlainValue}).
     *
     * @param value the value
     * @return the plain value, {@code null} for {@code undefined}
     * @throws ScriptException          if the value is no plain value (a {@code TypeError}) or the memory runs out
     * @throws IllegalArgumentException if the value is released
     * @throws IllegalStateException    if the machine is closed
     */
    public @Nullable Object findPlainValue(@NotNull ScriptDebugValue value) throws ScriptException {
        if (value.findOwner() == null) {
            if (value.getType() == ScriptDebugValue.Type.NULL) {
                return ScriptNull.INSTANCE;
            }

            return value.findPrimitive() instanceof Double number ? ScriptPlainValueUtils.toHostNumber(number) : value.findPrimitive();
        }

        return this.run(() -> {
            long scriptValue = this.toScriptValue(value);

            try {
                return this.machine.readPlainValue(scriptValue, "The value");
            } finally {
                this.machine.freeValue(scriptValue);
            }
        });
    }

    /**
     * Releases the object of a value; does nothing for a value that holds none or was released.
     *
     * @param value the value
     * @throws IllegalStateException if the machine is closed
     */
    public void release(@NotNull ScriptDebugValue value) {
        if (value.findOwner() != this) {
            return;
        }

        this.runWithoutScript(() -> {
            this.releaseValue(value);

            return null;
        });
    }

    /**
     * Releases the objects of all values of the debugger.
     *
     * @throws IllegalStateException if the machine is closed
     */
    public void releaseAll() {
        this.runWithoutScript(() -> {
            for (ScriptDebugValue value : List.copyOf(this.values)) {
                this.releaseValue(value);
            }

            return null;
        });
    }

    /**
     * Applies the settings and an armed pause request when a call from outside starts.
     *
     * @throws ScriptException if the memory runs out
     */
    void onCallStarted() throws ScriptException {
        this.applySettings();
        this.applyPauseRequest();
    }

    /**
     * Applies changed settings and a pause request at a step check of the running call.
     */
    void onPoll() {
        try {
            this.applySettings();
        } catch (ScriptException exception) {
            this.appliedVersion = NO_SETTINGS;
        }

        this.applyPauseRequest();
    }

    /**
     * Ends a step when the call from outside that it ran in ends.
     */
    void onCallEnded() {
        if (this.armedStep != STEP_NONE && this.armedStep != STEP_PAUSE) {
            this.machine.getDebugExports().setStep.call(STEP_NONE);

            this.armedStep = STEP_NONE;
        }
    }

    /**
     * Drops the state of the debug build and the held values when a restore replaced the script state: the settings apply again at the next
     * call.
     */
    void onMemoryRestored() {
        this.appliedVersion = NO_SETTINGS;
        this.armedStep      = STEP_NONE;
        this.helper         = ScriptValueUtils.UNDEFINED;
        this.epoch++;

        for (ScriptDebugValue value : this.values) {
            value.clearObject();
        }

        this.values.clear();
    }

    /**
     * Answers the import {@code debug_skip_file}: the slots hold the address and the length of a file name and receive whether it is skipped.
     */
    void readSkippedFile(@NotNull MemorySegment slots) {
        long address = Integer.toUnsignedLong(slots.get(ValueLayout.JAVA_INT, 0));
        int length = slots.get(ValueLayout.JAVA_INT, WasmtimeLibrary.SLOT_SIZE);
        String fileName = this.machine.readMemoryText(address, length);
        boolean skipped = fileName.equals(EVAL_FILE_NAME) || fileName.equals(HELPER_FILE_NAME) || this.skippedFiles.test(fileName);

        slots.set(ValueLayout.JAVA_INT, 0, skipped ? SKIPPED : NOT_SKIPPED);
    }

    /**
     * Runs a pause for the import {@code debug_pause}, whose slots hold the reason and the breakpoint id: tells the listener, runs the tasks of
     * the other threads until one resumes the code, and arms the step it chose.
     *
     * @param slots the slots of the import
     * @throws IllegalStateException if the machine closes during the pause or a call within it traps
     */
    void pause(@NotNull MemorySegment slots) {
        ScriptPause.Reason reason = ScriptPause.Reason.findReason(slots.get(ValueLayout.JAVA_INT, 0));
        int breakpointId = slots.get(ValueLayout.JAVA_INT, WasmtimeLibrary.SLOT_SIZE);

        this.armedStep = STEP_NONE;

        this.machine.runPause(() -> this.runPause(reason, breakpointId));
    }

    /**
     * Ends a pause and stops the paused call with a trap when the machine closes.
     */
    void abortPause() {
        this.aborted = true;

        this.tasks.add(new DebugTask<>(() -> null, false));
    }

    private void runPause(@NotNull ScriptPause.Reason reason, int breakpointId) {
        this.paused     = true;
        this.resumeStep = STILL_PAUSED;

        ScriptPause created = this.createPause(reason, breakpointId);

        synchronized (this.pauseLock) {
            this.pause = created;
        }

        ScriptDebugListener current = this.listener;

        if (current != null) {
            current.onPaused(created);
        }

        while (this.resumeStep == STILL_PAUSED && !this.aborted) {
            DebugTask<?> task = this.takeTask();

            if (task.claim()) {
                task.run();
            }
        }

        created.end();

        synchronized (this.pauseLock) {
            this.pause = null;

            this.skipPauseTasks();
        }

        this.paused = false;

        if (this.aborted) {
            throw Exceptions.newIllegalStateException("The script machine closed during a pause of the debugger");
        }

        int step = this.resumeStep;

        this.machine.getDebugExports().setStep.call(step);

        this.armedStep = step;

        if (current != null) {
            current.onResumed(created);
        }
    }

    /**
     * Creates the pause with its frames; a pause whose frames cannot be read for a lack of memory or budget has none.
     */
    private @NotNull ScriptPause createPause(@NotNull ScriptPause.Reason reason, int breakpointId) {
        ScriptBreakpoint breakpoint = null;

        for (ScriptBreakpoint applied : this.appliedBreakpoints) {
            if (applied.getId() == breakpointId) {
                breakpoint = applied;

                break;
            }
        }

        ScriptDebugExports exports = this.machine.getDebugExports();
        ScriptDebugValue exception = null;

        if (reason == ScriptPause.Reason.EXCEPTION) {
            try {
                exception = this.call(() -> this.createValue(exports.getException.call()));
            } catch (ScriptException failure) {
                exception = null;
            }
        }

        ScriptPause created = new ScriptPause(reason, breakpoint, exception);

        try {
            Object frames = this.call(() -> {
                long value = this.machine.checkResult(exports.getFrames.call());

                try {
                    return this.machine.readPlainValue(value, "The frames");
                } finally {
                    this.machine.freeValue(value);
                }
            });

            for (Object frame : (List<?>) Objects.requireNonNull(frames)) {
                Map<?, ?> fields = (Map<?, ?>) frame;

                created.addFrame(new ScriptDebugFrame(created, readNumber(fields, "id", 0), readText(fields, "functionName"),
                                                      readText(fields, "fileName"), readNumber(fields, "line", 1), readNumber(fields, "column", 1)));
            }
        } catch (ScriptException failure) {
            return created;
        }

        return created;
    }

    /**
     * Completes the tasks that only a pause runs and that the ended pause left, without running them.
     */
    private void skipPauseTasks() {
        for (Iterator<DebugTask<?>> iterator = this.tasks.iterator(); iterator.hasNext(); ) {
            DebugTask<?> task = iterator.next();

            if (task.pauseOnly) {
                iterator.remove();
                task.skip();
            }
        }
    }

    private @NotNull DebugTask<?> takeTask() {
        boolean interrupted = false;

        try {
            while (true) {
                try {
                    return this.tasks.take();
                } catch (InterruptedException exception) {
                    interrupted = true;
                }
            }
        } finally {
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }

    /**
     * Resumes the lasting pause with a step; a step that reaches the pause after it ended is dropped and never resumes a later pause.
     */
    private void resumeWith(int step) {
        ScriptPause target = this.pause;

        if (target != null) {
            this.runInPause(target, () -> this.resumeStep = step);
        }
    }

    /**
     * Runs an operation on the machine's thread within a pause and waits for it: at once on that thread, else as a task that only this pause
     * runs.
     *
     * @return {@code true} if the operation ran, {@code false} if the pause ended before it could run
     */
    private boolean runInPause(@NotNull ScriptPause target, @NotNull Runnable operation) {
        if (this.machine.isMachineThread()) {
            if (this.pause != target) {
                return false;
            }

            operation.run();

            return true;
        }

        DebugTask<Boolean> task = new DebugTask<>(() -> {
            if (this.pause != target) {
                return Boolean.FALSE;
            }

            operation.run();

            return Boolean.TRUE;
        }, true);

        synchronized (this.pauseLock) {
            if (this.pause != target) {
                return false;
            }

            this.tasks.add(task);
        }

        try {
            return Boolean.TRUE.equals(task.await());
        } catch (ScriptException exception) {
            throw Exceptions.newIllegalStateException(exception, "The debugger failed: {0}", exception.getMessage());
        }
    }

    /**
     * Counts a change of the settings and lets a lasting pause apply it.
     */
    private void changeSettings() {
        synchronized (this.settingsLock) {
            this.settingsVersion++;
        }

        if (this.pause != null) {
            this.tasks.add(new DebugTask<>(() -> {
                this.applySettings();

                return null;
            }, false));
        }
    }

    /**
     * Brings the debug build to the settings when they changed since they were last applied: no breakpoints, then the settings and the
     * breakpoints, and the armed step again.
     */
    private void applySettings() throws ScriptException {
        int version;
        boolean enabledNow;
        boolean breakpointsActiveNow;
        ExceptionPause exceptionPauseNow;
        List<ScriptBreakpoint> breakpointsNow;

        synchronized (this.settingsLock) {
            if (this.settingsVersion == this.appliedVersion) {
                return;
            }

            version              = this.settingsVersion;
            enabledNow           = this.enabled;
            breakpointsActiveNow = this.breakpointsActive;
            exceptionPauseNow    = this.exceptionPause;
            breakpointsNow       = List.copyOf(this.breakpoints);
        }

        ScriptDebugExports exports = this.machine.getDebugExports();

        exports.clear.call();
        exports.enable.call(enabledNow ? 1 : 0);
        exports.activateBreakpoints.call(breakpointsActiveNow ? 1 : 0);
        exports.pauseOnExceptions.call(exceptionPauseNow.getCode());
        exports.setStep.call(this.armedStep);

        this.appliedBreakpoints = breakpointsNow;
        this.appliedVersion     = version;

        for (ScriptBreakpoint breakpoint : breakpointsNow) {
            byte[] fileName = breakpoint.getFileName().getBytes(StandardCharsets.UTF_8);
            long address = this.machine.writeMemoryText(fileName);
            long status = exports.addBreakpoint.call(breakpoint.getId(), address, fileName.length, breakpoint.getLine());

            this.machine.freeMemory(address);

            if (status != 0) {
                this.appliedVersion = NO_SETTINGS;

                throw this.machine.takeScriptException();
            }
        }
    }

    private void applyPauseRequest() {
        if (!this.pauseRequested) {
            return;
        }

        this.pauseRequested = false;
        this.armedStep      = STEP_PAUSE;

        this.machine.getDebugExports().setStep.call(STEP_PAUSE);
    }

    /**
     * Runs an operation on the machine's thread: at once on it, else within a lasting pause or as a task of the machine, whichever comes first.
     */
    private <T> @Nullable T run(@NotNull DebugOperation<T> operation) throws ScriptException {
        if (this.machine.isMachineThread()) {
            return operation.run();
        }

        DebugTask<T> task = new DebugTask<>(operation, false);

        this.tasks.add(task);

        try {
            this.machine.submit(() -> {
                if (task.claim()) {
                    this.tasks.remove(task);

                    task.run();
                }
            });
        } catch (IllegalStateException exception) {
            this.tasks.remove(task);

            throw exception;
        }

        return task.await();
    }

    /**
     * Runs an operation that runs no script code as {@link #run} does.
     */
    private void runWithoutScript(@NotNull DebugOperation<Void> operation) {
        try {
            this.run(operation);
        } catch (ScriptException exception) {
            throw Exceptions.newIllegalStateException(exception, "The debugger failed: {0}", exception.getMessage());
        }
    }

    /**
     * Runs a call of the machine from any thread: within the lasting pause when the code is paused, else as a call of the machine.
     *
     * @param <T>  the type of the result
     * @param body the call
     * @return the result of the call
     * @throws ScriptException       if the call throws, runs out of memory or budget, or traps
     * @throws IllegalStateException if the machine is closed or waits for a restored snapshot
     */
    <T> @Nullable T runCall(@NotNull ScriptMachine.MachineTask<T, ScriptException> body) throws ScriptException {
        return this.run(() -> this.call(body));
    }

    /**
     * Runs script code of the debugger on the machine's thread: within the lasting pause, or as a call of the machine.
     */
    private <T> @Nullable T call(@NotNull ScriptMachine.MachineTask<T, ScriptException> body) throws ScriptException {
        return this.paused ? this.machine.runPausedCall(body) : this.machine.runDebuggerCall(body);
    }

    private void checkFrame(@NotNull ScriptDebugFrame frame) {
        if (frame.getPause() != this.pause || frame.getPause().isEnded() || !this.paused) {
            throw Exceptions.newIllegalStateException("The pause of the frame ended");
        }
    }

    /**
     * @return the helper object, evaluated at the first use in the current script state
     */
    private long getHelper() throws ScriptException {
        if (this.helper != ScriptValueUtils.UNDEFINED) {
            return this.helper;
        }

        long factory = this.machine.evaluateValue(HELPER_FILE_NAME, readHelperSource());
        long evalFunction = this.machine.getDebugExports().getEval.call();
        long global = this.machine.getGlobalValue();

        try {
            this.helper = this.machine.callValue(factory, ScriptValueUtils.UNDEFINED, new long[]{evalFunction, global});
        } finally {
            this.machine.freeValue(factory);
            this.machine.freeValue(evalFunction);
            this.machine.freeValue(global);
        }

        return this.helper;
    }

    /**
     * Calls a function of the helper object with arguments that {@link #toScriptValue} converts.
     *
     * @return the owned result
     */
    private long callHelper(@NotNull String name, @Nullable Object @NotNull ... arguments) throws ScriptException {
        long[] scriptValues = new long[arguments.length];
        int count = 0;

        try {
            for (; count < arguments.length; count++) {
                scriptValues[count] = this.toScriptValue(arguments[count]);
            }

            return this.callHelperValues(name, scriptValues);
        } finally {
            for (int index = 0; index < count; index++) {
                this.machine.freeValue(scriptValues[index]);
            }
        }
    }

    /**
     * Calls a function of the helper object with borrowed script values.
     *
     * @return the owned result
     */
    private long callHelperValues(@NotNull String name, long @NotNull ... arguments) throws ScriptException {
        long helperObject = this.getHelper();
        long function = this.machine.getPropertyOf(helperObject, name);

        try {
            return this.machine.callValue(function, helperObject, arguments);
        } finally {
            this.machine.freeValue(function);
        }
    }

    /**
     * Calls a function of the helper object that returns {@code [true, result]} or {@code [false, thrown value]}.
     */
    private @NotNull ScriptDebugResult callHelperForResult(@NotNull String name, @Nullable Object @NotNull ... arguments) throws ScriptException {
        return this.createResult(this.callHelper(name, arguments));
    }

    /**
     * Creates the result of a pair {@code [completed, value]}, which it frees.
     */
    private @NotNull ScriptDebugResult createResult(long pair) throws ScriptException {
        try {
            long completed = this.machine.getIndexOf(pair, 0);
            ScriptDebugValue value = this.createValue(this.machine.getIndexOf(pair, 1));

            return new ScriptDebugResult(value, completed != ScriptValueUtils.newBoolean(true));
        } finally {
            this.machine.freeValue(pair);
        }
    }

    private @NotNull ScriptDebugResult evaluateInFrame(@NotNull ScriptDebugFrame frame, @NotNull String source) throws ScriptException {
        ScriptDebugExports exports = this.machine.getDebugExports();
        long local = this.machine.checkResult(exports.getScope.call(frame.getId(), SCOPE_LOCAL));
        long closure = ScriptValueUtils.UNDEFINED;
        long thisValue = ScriptValueUtils.UNDEFINED;
        long text = ScriptValueUtils.UNDEFINED;

        try {
            closure   = this.machine.checkResult(exports.getScope.call(frame.getId(), SCOPE_CLOSURE));
            thisValue = this.machine.checkResult(exports.getScope.call(frame.getId(), SCOPE_THIS));
            text      = this.machine.toValue(source);

            long evaluated = this.callHelperValues("evaluateFrame", local, closure, thisValue, text);

            try {
                this.writeScope(frame, SCOPE_LOCAL, evaluated, 2);
                this.writeScope(frame, SCOPE_CLOSURE, evaluated, 3);
            } catch (ScriptException | RuntimeException failure) {
                this.machine.freeValue(evaluated);

                throw failure;
            }

            return this.createResult(evaluated);
        } finally {
            this.machine.freeValue(local);
            this.machine.freeValue(closure);
            this.machine.freeValue(thisValue);
            this.machine.freeValue(text);
        }
    }

    /**
     * Writes the changed variables of an evaluation in a frame, an element of its result, into a scope of the frame.
     */
    private void writeScope(@NotNull ScriptDebugFrame frame, int scope, long evaluated, int index) throws ScriptException {
        long changes = this.machine.getIndexOf(evaluated, index);

        try {
            if (this.machine.getDebugExports().setScope.call(frame.getId(), scope, changes) != 0) {
                throw this.machine.takeScriptException();
            }
        } finally {
            this.machine.freeValue(changes);
        }
    }

    private @NotNull List<@NotNull ScriptDebugProperty> listProperties(@NotNull ScriptDebugValue object, boolean ownOnly) throws ScriptException {
        long list = this.callHelper("listProperties", object, ownOnly);
        List<ScriptDebugProperty> properties = new ArrayList<>();

        try {
            long descriptionList = this.machine.getIndexOf(list, 0);
            Object descriptions;

            try {
                descriptions = this.machine.readPlainValue(descriptionList, "The property descriptions");
            } finally {
                this.machine.freeValue(descriptionList);
            }

            long valueList = this.machine.getIndexOf(list, 1);

            try {
                List<?> entries = (List<?>) Objects.requireNonNull(descriptions);

                for (int index = 0; index < entries.size(); index++) {
                    Map<?, ?> fields = (Map<?, ?>) entries.get(index);
                    long entry = this.machine.getIndexOf(valueList, index);
                    ScriptDebugValue value = null;
                    ScriptDebugValue getter = null;
                    ScriptDebugValue setter = null;

                    if (readFlag(fields, "accessor")) {
                        try {
                            getter = this.createValue(this.machine.getIndexOf(entry, 0));
                            setter = this.createValue(this.machine.getIndexOf(entry, 1));
                        } finally {
                            this.machine.freeValue(entry);
                        }
                    } else {
                        value = this.createValue(entry);
                    }

                    properties.add(new ScriptDebugProperty(
                            readText(fields, NAME_KEY), readFlag(fields, "symbol"), readFlag(fields, "own"),
                            readFlag(fields, "enumerable"), readFlag(fields, "configurable"), readFlag(fields, "writable"),
                            value, getter, setter
                    ));
                }
            } finally {
                this.machine.freeValue(valueList);
            }
        } finally {
            this.machine.freeValue(list);
        }

        return properties;
    }

    /**
     * Creates the value of an owned script value: it holds an object, function, symbol or big integer and frees any other value.
     */
    private @NotNull ScriptDebugValue createValue(long value) throws ScriptException {
        Map<?, ?> description;

        try {
            long described = this.callHelperValues("describe", value);

            try {
                description = (Map<?, ?>) Objects.requireNonNull(this.machine.readPlainValue(described, "The description"));
            } finally {
                this.machine.freeValue(described);
            }
        } catch (ScriptException | RuntimeException failure) {
            this.machine.freeValue(value);

            throw failure;
        }

        ScriptDebugValue.Type type = findType(description.get(TYPE_KEY));
        ScriptDebugValue.Subtype subtype = ScriptDebugValue.Subtype.findSubtype(readText(description, SUBTYPE_KEY));
        Object primitive = description.get(VALUE_KEY) instanceof Number number ? (Object) number.doubleValue() : description.get(VALUE_KEY);
        boolean held = type == ScriptDebugValue.Type.OBJECT || type == ScriptDebugValue.Type.FUNCTION || type == ScriptDebugValue.Type.SYMBOL ||
                       type == ScriptDebugValue.Type.BIG_INT;

        if (!held) {
            this.machine.freeValue(value);
        }

        ScriptDebugValue created = new ScriptDebugValue(
                type, primitive, readText(description, DESCRIPTION_KEY),
                readText(description, CLASS_NAME_KEY), subtype, readText(description, NAME_KEY),
                readNumber(description, LENGTH_KEY, ScriptDebugValue.NO_LENGTH),
                held ? this : null, this.epoch, held ? value : ScriptValueUtils.UNDEFINED
        );

        if (held) {
            this.values.add(created);
        }

        return created;
    }

    /**
     * Converts an argument to an owned script value: a value of this debugger to its script value, anything else as a host value.
     */
    private long toScriptValue(@Nullable Object argument) throws ScriptException {
        if (!(argument instanceof ScriptDebugValue value)) {
            return this.machine.toValue(argument);
        }

        if (value.findOwner() != null) {
            if (value.findOwner() != this || value.getEpoch() != this.epoch || value.getObject() == ScriptValueUtils.UNDEFINED) {
                throw Exceptions.newIllegalArgumentException("The value {0} is released", value.getDescription());
            }

            return this.machine.dupValue(value.getObject());
        }

        return switch (value.getType()) {
            case NULL -> ScriptValueUtils.NULL;
            case BOOLEAN, NUMBER, STRING -> this.machine.toValue(value.findPrimitive());
            default -> ScriptValueUtils.UNDEFINED;
        };
    }

    private void releaseValue(@NotNull ScriptDebugValue value) {
        if (value.getEpoch() == this.epoch && value.getObject() != ScriptValueUtils.UNDEFINED) {
            this.machine.freeValue(value.getObject());
        }

        value.clearObject();

        this.values.remove(value);
    }
}
