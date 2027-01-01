package org.fogofwarlabs.sc4j.engine.script;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.work.DedicatedExecutor;
import org.fogofwarlabs.sc4j.base.work.ThreadSpec;
import org.fogofwarlabs.sc4j.engine.random.DeterministicRandom;
import org.fogofwarlabs.sc4j.engine.random.PcgRandom;
import org.fogofwarlabs.sc4j.engine.random.RandomState;
import org.fogofwarlabs.sc4j.engine.script.wasmtime.*;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Runs scripts in one QuickJS runtime and context: the QuickJS build in a wasmtime store of its own, whose linear memory holds the whole
 * script heap. The owner evaluates code ({@link #evaluate}), calls global functions ({@link #call}) and gives scripts host functions
 * ({@link #defineFunction}) and host objects by handle ({@link #createHandles}).
 * <p>
 * Determinism: the same calls with the same arguments give the same results, memory and fuel on every machine of the same settings, on
 * every platform. A call from outside drains the pending jobs (promise reactions) before it returns; a nested call of a host function
 * leaves them to it.
 * <p>
 * Values: every value between host and script follows one rule, in both directions and inside arrays and objects: a Java {@code null} is
 * {@code undefined} (only as a whole value, never inside an array or object), {@link ScriptNull#INSTANCE} is {@code null}, a {@link Boolean}
 * a boolean, a {@link String} a string, a {@link List} an array and a {@link Map} with {@link String} keys a plain object
 * of its entries in their order. A number reaches the host as an {@link Integer} when it is integral in the range of an {@code int} and not
 * {@code -0}, else as a {@link Double}; the host may also pass a {@link Short}, {@link Byte}, {@link Long} (exact up to 2<sup>53</sup>),
 * {@link Float}, {@code int[]} or {@code double[]}. The results of {@link #evaluate} and {@link #call}, the arguments that a host function
 * reads with {@link ScriptCall#findPlainValue} and the plain values of the debugger are such values; a script value that is none, such as a
 * function or an object with a getter, is refused with a {@code TypeError}.
 * <p>
 * Thread: every call runs on the machine's own thread, whose stack holds the native stack of the Wasm code; a deep recursion ends with the
 * script's own {@code RangeError}, never on the native stack limit. The caller waits for the call. A host function runs on the machine's
 * thread and may call the machine again; nothing else may call the machine while a call runs.
 * <p>
 * Cost: a machine holds a thread with a stack of 304 MiB, which Windows commits at the start of the thread, and two stores (the current one
 * and a spare one for restores), each with a linear memory of at least the size of a new machine and growing with the script heap. A machine
 * serves one game or one isolated mod, never one unit or one player.
 * <p>
 * Budget: every call from outside runs under the budget of the machine ({@link #setBudget}): a call that reaches its step limit or uses up its
 * soft fuel limit is ended cleanly ({@link ScriptBudgetException}); one that uses up its hard fuel limit traps ({@link ScriptTrapException}). A
 * call that runs out of memory ends with an error that no {@code catch} of the script stops ({@link ScriptMemoryException}). The steps of a call
 * count the interrupt polls of QuickJS and depend only on the code that runs; the fuel counts the Wasm instructions and also depends on the
 * history of the heap. Both count from the start of a call from outside to its return, nested calls of its host functions and pending jobs
 * included. The usage of the last call ({@link #getLastCallUsage()}) and of the running call so far ({@link #getRunningCallUsage()}) gives both
 * with the budget of the call.
 * <p>
 * Debugging: a machine of debuggable settings ({@link ScriptMachineSettings#isDebuggable()}) runs the debug build of QuickJS and has a
 * {@link ScriptDebugger}; its memory, fuel and state hash differ from those of a machine of the release build.
 * <p>
 * State: the machine is a part of a game's state snapshot ({@link SnapshotContributor}) and state hash ({@link StateHashContributor}), which
 * is how a game rolls it back. Its owner registers it with the game while the game's systems attach, with the scope of the machine
 * ({@link org.fogofwarlabs.sc4j.engine.game.Game#addStateContributor}): both state hashes hold a {@link StateScope#SHARED} machine, the full
 * state hash only a {@link StateScope#MACHINE} one, and neither hash nor the snapshot a {@link StateScope#LOCAL} one. An owner may instead mix
 * and write the machine as part of its own state. A machine kept outside a game captures and restores its state in memory with a
 * {@link ScriptSnapshot}. A restore of a state whose memory is not smaller than the current one copies the memory in place, one with a smaller
 * memory goes into the spare store. Snapshots, the recovery point and the hash cover the memory above the stack of the Wasm code (the stack
 * holds nothing between calls), the state of the machine's own random generator and the slots of its handle pools.
 */
public final class ScriptMachine implements SnapshotContributor, StateHashContributor, AutoCloseable {
    /**
     * The stack size of the machine's thread: the native stack of the Wasm code and room for the host frames around it.
     */
    private static final long THREAD_STACK_SIZE = WasmtimeEngine.MAX_WASM_STACK_SIZE + 16L * 1024 * 1024;
    private static final @NotNull String THREAD_NAME = "script-machine";

    private static final int WASI_ERRNO_BADF = 8;
    private static final int WASI_ERRNO_NOSYS = 52;

    private static final int EVAL_TYPE_GLOBAL = 0;
    private static final int EVAL_FLAG_COMPILE_ONLY = 32;
    private static final int RUN_JOBS = 1;
    private static final int LEAVE_JOBS = 0;
    private static final int MAX_FUNCTION_INDEX = Short.MAX_VALUE;
    private static final long INITIALIZED = 0;
    private static final long JOBS_RUN = 0;
    private static final long PLAIN_VALUE_WRITTEN = 0;
    private static final long PLAIN_VALUE_EXCEPTION = -1;
    private static final long NO_ADDRESS = 0;
    private static final long ADDRESS_MASK = 0xFFFFFFFFL;

    private static final @NotNull ValueLayout.OfLong MEMORY_LONG = ValueLayout.JAVA_LONG_UNALIGNED.withOrder(ByteOrder.LITTLE_ENDIAN);
    private static final @NotNull ValueLayout.OfInt MEMORY_INT = ValueLayout.JAVA_INT_UNALIGNED.withOrder(ByteOrder.LITTLE_ENDIAN);

    /**
     * The random bits of one draw of {@code Math.random()}: the fraction of a {@code double}, which the build takes from the high bits of 64.
     */
    private static final int RANDOM_FRACTION_BITS = 52;

    private static final @NotNull String STACK_PROPERTY = "stack";
    private static final @NotNull String NAME_PROPERTY = "name";
    private static final @NotNull String MESSAGE_PROPERTY = "message";
    private static final @NotNull String UNKNOWN_EXCEPTION = "The script threw a value without a text";
    private static final @NotNull String STEP_LIMIT_MESSAGE = "The call reached its step limit";
    private static final @NotNull String SOFT_FUEL_LIMIT_MESSAGE = "The call used up its soft fuel limit";

    /**
     * Represents a piece of work of the machine's thread.
     *
     * @param <T> the type of the result
     * @param <E> the type of the checked exception
     */
    @FunctionalInterface
    interface MachineTask<T, E extends Exception> {
        @Nullable T run() throws E;
    }

    /**
     * Holds one store with an instance of the QuickJS build and the exports that the machine calls.
     */
    private final class MachineInstance implements AutoCloseable {
        private final @NotNull WasmtimeInstance instance;
        private final @NotNull WasmtimeMemory memory;
        private final @NotNull WasmtimeGlobal stackPointer;
        private final long stackHigh;

        private final @NotNull WasmtimeFunction allocate;
        private final @NotNull WasmtimeFunction free;
        private final @NotNull WasmtimeFunction freeValue;
        private final @NotNull WasmtimeFunction newString;
        private final @NotNull WasmtimeFunction convertToString;
        private final @NotNull WasmtimeFunction freeString;
        private final @NotNull WasmtimeFunction getGlobalObject;
        private final @NotNull WasmtimeFunction getProperty;
        private final @NotNull WasmtimeFunction setProperty;
        private final @NotNull WasmtimeFunction evaluate;
        private final @NotNull WasmtimeFunction call;
        private final @NotNull WasmtimeFunction takeException;
        private final @NotNull WasmtimeFunction newFunction;
        private final @NotNull WasmtimeFunction isUncatchable;
        private final @NotNull WasmtimeFunction getThrownStack;
        private final @NotNull WasmtimeFunction throwError;
        private final @NotNull WasmtimeFunction throwValue;
        private final @NotNull WasmtimeFunction runPendingJobs;
        private final @NotNull WasmtimeFunction resetSteps;
        private final @NotNull WasmtimeFunction getSteps;
        private final @NotNull WasmtimeFunction writePlainValue;
        private final @NotNull WasmtimeFunction readPlainValue;
        private final @NotNull WasmtimeFunction dupValue;
        private final @NotNull WasmtimeFunction getIndex;

        private final @Nullable ScriptDebugExports debugExports;

        MachineInstance(@NotNull WasmtimeModule module) {
            this.instance = new WasmtimeInstance(module, ScriptMachine.this::resolveImport, ScriptBudget.UNLIMITED_FUEL);

            try {
                this.memory       = this.instance.getMemory("memory");
                this.stackPointer = this.instance.getGlobal("__stack_pointer");
                this.stackHigh    = this.instance.getGlobal("__stack_high").getValue() & ADDRESS_MASK;

                this.allocate        = this.instance.getFunction("sc4j_malloc");
                this.free            = this.instance.getFunction("sc4j_free");
                this.freeValue       = this.instance.getFunction("sc4j_free_value");
                this.newString       = this.instance.getFunction("sc4j_new_string");
                this.convertToString = this.instance.getFunction("sc4j_to_string");
                this.freeString      = this.instance.getFunction("sc4j_free_string");
                this.getGlobalObject = this.instance.getFunction("sc4j_get_global");
                this.getProperty     = this.instance.getFunction("sc4j_get_property");
                this.setProperty     = this.instance.getFunction("sc4j_set_property");
                this.evaluate        = this.instance.getFunction("sc4j_eval");
                this.call            = this.instance.getFunction("sc4j_call");
                this.takeException   = this.instance.getFunction("sc4j_take_exception");
                this.newFunction     = this.instance.getFunction("sc4j_new_function");
                this.isUncatchable   = this.instance.getFunction("sc4j_is_uncatchable");
                this.getThrownStack  = this.instance.getFunction("sc4j_get_thrown_stack");
                this.throwError      = this.instance.getFunction("sc4j_throw_error");
                this.throwValue      = this.instance.getFunction("sc4j_throw_value");
                this.runPendingJobs  = this.instance.getFunction("sc4j_run_pending_jobs");
                this.resetSteps      = this.instance.getFunction("sc4j_reset_steps");
                this.getSteps        = this.instance.getFunction("sc4j_get_steps");
                this.writePlainValue = this.instance.getFunction("sc4j_write_plain_value");
                this.readPlainValue  = this.instance.getFunction("sc4j_read_plain_value");
                this.dupValue        = this.instance.getFunction("sc4j_dup_value");
                this.getIndex        = this.instance.getFunction("sc4j_get_index");

                this.debugExports = ScriptMachine.this.debugger != null ? new ScriptDebugExports(this.instance) : null;
            } catch (RuntimeException | Error failure) {
                this.instance.close();

                throw failure;
            }
        }

        /**
         * Runs the start code of the build and creates the QuickJS runtime and context.
         *
         * @param settings the settings of the machine
         * @throws IllegalStateException if the build cannot create its runtime
         */
        void initialize(@NotNull ScriptMachineSettings settings) {
            this.instance.getFunction("_initialize").call();

            long status = this.instance.getFunction("sc4j_init").call(settings.getSeed(), settings.getMemoryLimit());

            if (status != INITIALIZED) {
                throw Exceptions.newIllegalStateException("The QuickJS build cannot create its runtime: {0}", status);
            }
        }

        /**
         * Closes the instance of the module.
         */
        @Override
        public void close() {
            this.instance.close();
        }
    }

    private static long toAddress(long pointer) {
        return pointer & ADDRESS_MASK;
    }

    private static boolean isOutOfFuel(@Nullable Throwable failure) {
        return failure instanceof WasmtimeException wasmtimeTrap && wasmtimeTrap.getTrapCode() == WasmtimeException.OUT_OF_FUEL_TRAP_CODE ||
               failure instanceof ScriptTrapException scriptTrap && scriptTrap.isOutOfFuel();
    }

    /**
     * Checks a host value for a script and encodes a list, map or array into the bytes of a plain value.
     *
     * @param value the host value
     * @return the value, or the bytes of its plain value
     * @throws IllegalArgumentException if scripts do not accept the value
     */
    static @Nullable Object prepareHostValue(@Nullable Object value) {
        if (value instanceof ScriptNull) {
            return value;
        }

        if (value instanceof List || value instanceof Map || value instanceof int[] || value instanceof double[]) {
            return ScriptPlainValueUtils.encode(value);
        }

        if (value != null && !(value instanceof Integer || value instanceof Short || value instanceof Byte || value instanceof Long ||
                               value instanceof Double || value instanceof Float || value instanceof Boolean || value instanceof String)) {
            throw Exceptions.newIllegalArgumentException("Scripts do not accept a value of {0}", value.getClass().getName());
        }

        return value;
    }


    private final @NotNull ScriptRuntime runtime;
    private final @NotNull ScriptMachineSettings settings;
    private final @NotNull WasmtimeModule module;
    private final @Nullable ScriptDebugger debugger;

    private final @NotNull DedicatedExecutor executor;

    private final @NotNull List<@NotNull ScriptFunction> functions;
    private final @NotNull List<@NotNull String> functionNames;
    private final @NotNull List<@NotNull ScriptHandles<?>> handlePools;
    private volatile boolean concurrentHandles;

    private final @NotNull DeterministicRandom random;
    private final boolean ownRandom;

    private @NotNull ScriptBudget budget;
    private @NotNull ScriptCallUsage lastCallUsage;

    private final @NotNull ScriptSnapshot recoveryPoint;
    private boolean recoveryPointMarked;

    private int depth;
    /**
     * The number of host functions that scripts called and that did not return, those of the calls that a debugger pauses included.
     */
    private int hostCallDepth;
    /**
     * The part of {@link #hostCallDepth} that belongs to the calls that a debugger pauses.
     */
    private int pausedHostCallDepth;

    private long uncatchableError;
    private long polledSteps;
    private @Nullable String budgetMessage;
    private boolean trapped;
    private @Nullable Throwable hostFailure;

    private boolean usable;
    private boolean closed;

    private @NotNull MachineInstance current;
    private @Nullable MachineInstance spare;
    private final long initialMemorySize;

    ScriptMachine(@NotNull ScriptRuntime runtime, @NotNull ScriptMachineSettings settings) {
        this.runtime  = runtime;
        this.settings = settings;
        this.module   = settings.isDebuggable() ? runtime.getDebugModule() : runtime.getModule();
        this.debugger = settings.isDebuggable() ? new ScriptDebugger(this) : null;

        this.executor = runtime.getWork().startExecutor(ThreadSpec.named(THREAD_NAME).withNumbering().withStackSize(THREAD_STACK_SIZE));

        this.functions         = new ArrayList<>();
        this.functionNames     = new ArrayList<>();
        this.handlePools       = new ArrayList<>();
        this.concurrentHandles = true;

        DeterministicRandom givenRandom = settings.findRandom();

        this.random    = givenRandom != null ? givenRandom : PcgRandom.factory().create(settings.getSeed());
        this.ownRandom = givenRandom == null;

        if (this.ownRandom) {
            this.random.setActive(true);
        }

        this.budget        = ScriptBudget.UNLIMITED;
        this.lastCallUsage = new ScriptCallUsage(0, 0, ScriptBudget.UNLIMITED);

        this.recoveryPoint       = new ScriptSnapshot();
        this.recoveryPointMarked = false;

        this.depth               = 0;
        this.hostCallDepth       = 0;
        this.pausedHostCallDepth = 0;

        this.uncatchableError = ScriptValueUtils.UNDEFINED;
        this.polledSteps      = 0;
        this.budgetMessage    = null;
        this.trapped          = false;
        this.hostFailure      = null;

        this.usable = true;
        this.closed = false;

        try {
            this.execute(() -> {
                NativeStackUtils.commitCurrentThreadStack();

                return null;
            });

            this.current = this.execute(this::createInitializedInstance);

            MachineInstance fresh = this.execute(() -> new MachineInstance(this.module));

            this.spare             = fresh;
            this.initialMemorySize = this.execute(() -> fresh.memory.getSize());
        } catch (RuntimeException | Error failure) {
            this.executor.close();

            throw failure;
        }
    }

    /**
     * @return the settings of the machine
     */
    public @NotNull ScriptMachineSettings getSettings() {
        return this.settings;
    }

    /**
     * @return the debugger of the machine, or {@code null} if its settings are not debuggable
     */
    public @Nullable ScriptDebugger findDebugger() {
        return this.debugger;
    }

    /**
     * @return the budget of every call from outside, {@link ScriptBudget#UNLIMITED} for a new machine
     */
    public @NotNull ScriptBudget getBudget() {
        return this.budget;
    }

    /**
     * Sets the budget of the later calls from outside.
     *
     * @param budget the budget
     * @throws IllegalStateException if the machine is closed or runs a call
     */
    public void setBudget(@NotNull ScriptBudget budget) {
        this.execute(() -> {
            this.checkNoCall();

            this.budget = budget;

            return null;
        });
    }

    /**
     * @return the steps and the fuel that the last call from outside used, its nested calls and pending jobs included, with the budget of that
     *         call; after a trap, the steps up to the last check
     */
    public @NotNull ScriptCallUsage getLastCallUsage() {
        return this.lastCallUsage;
    }

    /**
     * Reads the steps and the fuel that the running call from outside used so far, with its limits; a host function of the call reads them.
     * The reading takes no step and no fuel of the call.
     *
     * @return the usage of the running call so far
     * @throws IllegalStateException if the machine is closed or runs no call
     */
    public @NotNull ScriptCallUsage getRunningCallUsage() {
        return this.execute(() -> {
            if (this.depth == 0) {
                throw Exceptions.newIllegalStateException("The script machine runs no call");
            }

            MachineInstance target = this.current;
            long fuel = target.instance.getFuel();
            long steps = target.getSteps.call();

            target.instance.setFuel(fuel);

            return new ScriptCallUsage(steps, this.budget.getHardFuelLimit() - fuel, this.budget);
        });
    }

    /**
     * @return the size of the linear memory in bytes
     * @throws IllegalStateException if the machine is closed
     */
    public long getMemorySize() {
        return this.execute(() -> this.current.memory.getSize());
    }

    /**
     * @return {@code true} if the machine takes calls, {@code false} if it trapped without a recovery point and waits for a restored snapshot
     */
    public boolean isUsable() {
        return this.usable;
    }

    /**
     * Checks whether the calling code is part of a host function of the machine. During a pause of the debugger, the host functions of the paused
     * call count too.
     *
     * @return {@code true} if a host function runs and the current thread is the thread of the machine, {@code false} otherwise
     */
    public boolean isRunningHostFunction() {
        return this.executor.isCurrentThread() && this.hostCallDepth > 0;
    }


    /**
     * Creates a handle pool of this machine, which its snapshots hold. Machines that restore each other's snapshots create their pools in the
     * same order. The new pool removes the recovery point.
     *
     * @param <T>   the type of the host objects
     * @param codec writes and reads the host objects in a game's state snapshot
     * @return the created {@link ScriptHandles} instance
     * @throws IllegalStateException if the machine is closed or runs a call
     */
    public <T> @NotNull ScriptHandles<T> createHandles(@NotNull ScriptHandleCodec<T> codec) {
        return this.execute(() -> {
            this.checkNoCall();

            ScriptHandles<T> handles = new ScriptHandles<>(codec);

            this.handlePools.add(handles);

            this.concurrentHandles   = this.concurrentHandles && codec.canCaptureConcurrently();
            this.recoveryPointMarked = false;

            return handles;
        });
    }

    /**
     * Defines a global function of the scripts that calls a host function. Machines that restore each other's snapshots define their host
     * functions in the same order. The definition removes the recovery point.
     *
     * @param name          the global name of the function
     * @param argumentCount the {@code length} of the function, the number of arguments it expects
     * @param function      the host function
     * @throws ScriptException          if the scripts refuse the global name
     * @throws IllegalArgumentException if the argument count is negative
     * @throws IllegalStateException    if the machine is closed, runs a call, waits for a restored snapshot or has 32768 host functions
     */
    public void defineFunction(@NotNull String name, int argumentCount, @NotNull ScriptFunction function) throws ScriptException {
        if (argumentCount < 0) {
            throw Exceptions.newIllegalArgumentException("The argument count {0} is negative", argumentCount);
        }

        this.execute(() -> {
            this.checkNoCall();

            if (this.functions.size() > MAX_FUNCTION_INDEX) {
                throw Exceptions.newIllegalStateException("The script machine has {0} host functions, the most it holds", this.functions.size());
            }

            return this.runCall(() -> this.defineGlobalFunction(name, argumentCount, function));
        });
    }

    /**
     * Evaluates global code. The completion value becomes a host value by the value rule of the class; one that is no plain value fails the
     * call with a {@code TypeError} after the code ran.
     *
     * @param fileName the file name of the code in error stacks
     * @param source   the code
     * @return the completion value, {@code null} for {@code undefined}
     * @throws ScriptException       if the code throws, does not compile, runs out of memory or budget, or completes with no plain value
     * @throws IllegalStateException if the machine is closed or waits for a restored snapshot
     */
    public @Nullable Object evaluate(@NotNull String fileName, @NotNull String source) throws ScriptException {
        return this.runCall(() -> this.takeResult(this.evaluateGlobal(fileName, source), Exceptions.format("The completion value of {0}", fileName)));
    }

    /**
     * Runs global code and drops its completion value, which may be any value.
     *
     * @param fileName the file name of the code in error stacks
     * @param source   the code
     * @throws ScriptException       if the code throws, does not compile or runs out of memory or budget
     * @throws IllegalStateException if the machine is closed or waits for a restored snapshot
     */
    public void run(@NotNull String fileName, @NotNull String source) throws ScriptException {
        this.runCall(() -> {
            long result = this.evaluateGlobal(fileName, source);

            if (ScriptValueUtils.getTag(result) == ScriptValueUtils.TAG_EXCEPTION) {
                throw this.takeScriptException();
            }

            this.current.freeValue.call(result);

            return null;
        });
    }

    /**
     * Compiles global code without running it and reports the first problem that the compiler finds. Any thread may check code while the
     * debugger pauses the machine: the check runs within the lasting pause.
     *
     * @param fileName the file name of the code
     * @param source   the code
     * @return the problem, or {@code null} if the code compiles
     * @throws ScriptException       if the compiler runs out of memory
     * @throws IllegalStateException if the machine is closed or waits for a restored snapshot
     */
    public @Nullable ScriptSyntaxProblem checkSyntax(@NotNull String fileName, @NotNull String source) throws ScriptException {
        ScriptDebugger target = this.debugger;

        if (target != null) {
            return target.runCall(() -> this.compileOnly(fileName, source));
        }

        return this.runCall(() -> this.compileOnly(fileName, source));
    }

    /**
     * Calls a global function. The arguments become script values and the result a host value by the value rule of the class; a result that
     * is no plain value fails the call with a {@code TypeError} after the function ran.
     *
     * @param functionName the global name of the function
     * @param arguments    the arguments, {@code null} for {@code undefined}
     * @return the result, {@code null} for {@code undefined}
     * @throws ScriptException          if the function throws, is no function, runs out of memory or budget, or returns no plain value
     * @throws IllegalArgumentException if an argument is or holds a value that scripts do not accept, contains itself or nests too deep
     * @throws IllegalStateException    if the machine is closed or waits for a restored snapshot
     */
    public @Nullable Object call(@NotNull String functionName, @Nullable Object @NotNull ... arguments) throws ScriptException {
        Object[] hostValues = new Object[arguments.length];

        for (int index = 0; index < arguments.length; index++) {
            hostValues[index] = prepareHostValue(arguments[index]);
        }

        return this.runCall(() -> {
            MachineInstance target = this.current;
            long global = target.getGlobalObject.call();
            long function = this.getPropertyValue(global, functionName);

            target.freeValue.call(global);

            if (ScriptValueUtils.getTag(function) == ScriptValueUtils.TAG_EXCEPTION) {
                throw this.takeScriptException();
            }

            long argumentAddress = hostValues.length > 0 ? this.allocate((long) hostValues.length * Long.BYTES) : NO_ADDRESS;
            long[] values = new long[hostValues.length];
            int count = 0;

            try {
                for (; count < hostValues.length; count++) {
                    values[count] = this.toScriptValue(hostValues[count]);

                    target.memory.getData().set(MEMORY_LONG, argumentAddress + (long) count * Long.BYTES, values[count]);
                }
            } catch (ScriptException exception) {
                this.releaseCall(function, values, count, argumentAddress);

                throw exception;
            }

            long result = target.call.call(function, ScriptValueUtils.UNDEFINED, hostValues.length, argumentAddress, this.getJobMode());

            this.releaseCall(function, values, count, argumentAddress);

            return this.takeResult(result, Exceptions.format("The result of {0}", functionName));
        });
    }

    /**
     * Runs the pending jobs (promise reactions) until none is left. A host function runs the jobs that the calling script queued so far within
     * the running call; from outside it is a call of its own, under the budget and the recovery point.
     *
     * @throws ScriptException       if a job fails, which leaves the later jobs pending, or runs out of memory or budget
     * @throws IllegalStateException if the machine is closed or waits for a restored snapshot
     */
    public void runPendingJobs() throws ScriptException {
        this.runCall(() -> {
            if (this.current.runPendingJobs.call() != JOBS_RUN) {
                throw this.takeScriptException();
            }

            return null;
        });
    }

    /**
     * Marks the recovery point: the state that the machine returns to when a later call traps, its memory, its own random generator and its
     * handle pools. With {@link ScriptMachineSettings#isRecoveryPointPerCall()} the machine marks one before every call from outside by itself;
     * a restored snapshot, a defined host function and a created handle pool remove the mark.
     *
     * @throws IllegalStateException if the machine is closed, runs a call or waits for a restored snapshot
     */
    public void markRecoveryPoint() {
        this.execute(() -> {
            this.checkIdle();
            this.captureState(this.recoveryPoint);

            this.recoveryPointMarked = true;

            return null;
        });
    }

    /**
     * Tests whether this part can write its state concurrently with the other parts of its game that answer {@code true}
     * ({@link StateSnapshotBuffer#capture}). Such a part's {@link #writeSnapshot} only reads, or changes
     * only state that no other part's {@link #writeSnapshot}, {@link StateHashContributor#contributeStateHash} or getter reads, and writes the same
     * values on any thread. It never runs while the game runs a tick or while the same part writes its state for another capture. A part made of
     * other contributors answers for them too ({@link SnapshotContributor#isConcurrentCaptureReady}). A part that answers {@code false} is written
     * alone, after every part before it and before every part after it, as a single writer writes it.
     * <p>
     * Writing runs on the machine's thread and reads only the machine's state; the codec of every handle pool must be ready
     * ({@link ScriptHandleCodec#canCaptureConcurrently()}).
     *
     * @return {@code true} if this part can write its state concurrently with other parts, {@code false} otherwise
     */
    @Override
    public boolean canCaptureConcurrently() {
        return this.concurrentHandles;
    }

    /**
     * Writes the state of the machine: whether it runs the debug build, the linear memory above the stack of the Wasm code, the stack pointer,
     * the state of its own random generator, the number of its host functions and the slots of its handle pools, the objects through the
     * codecs of the pools.
     *
     * @param writer the writer of the snapshot
     * @throws IllegalStateException if the machine is closed, runs a call or waits for a restored snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        this.execute(() -> {
            this.checkIdle();

            writer.writeBoolean(this.settings.isDebuggable());
            writer.writeBytes(this.current.memory.getData().asSlice(this.current.stackHigh).toArray(ValueLayout.JAVA_BYTE));
            writer.writeInt((int) this.current.stackPointer.getValue());

            if (this.ownRandom) {
                this.random.writeSnapshot(writer);
            }

            writer.writeInt(this.functions.size());
            writer.writeInt(this.handlePools.size());

            for (ScriptHandles<?> handles : this.handlePools) {
                handles.writeSnapshot(writer);
            }

            return null;
        });
    }

    /**
     * Reads the state of the machine back, replacing the current one. Afterwards the machine takes calls again and has no recovery point; after
     * a failed read it waits for a restored snapshot.
     *
     * @param reader the reader of the snapshot
     * @throws IOException           if the snapshot ends early, is of the other build, holds an invalid memory or random state, or its host functions or handle pools do not fit
     * @throws IllegalStateException if the machine is closed or runs a call
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        this.execute(() -> {
            this.checkNoCall();

            try {
                this.readState(reader);
            } catch (IOException | RuntimeException | Error failure) {
                this.usable = false;

                throw failure;
            }

            return null;
        });
    }

    /**
     * Mixes the state of the machine into the hash: the size of the linear memory and its bytes above the stack of the Wasm code, the stack
     * pointer, the state of its own random generator, the number of its host functions and the slots of its handle pools.
     *
     * @param hash  the hash being computed
     * @param scope the scope of the pass, {@link StateScope#SHARED} for the shared state hash or {@link StateScope#MACHINE} for the full one
     * @throws IllegalStateException if the machine is closed or runs a call
     */
    @Override
    public void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope) {
        this.execute(() -> {
            this.checkNoCall();

            MemorySegment data = this.current.memory.getData();
            long size = data.byteSize();

            hash.mixLong(size);

            for (long offset = this.current.stackHigh; offset < size; offset += Long.BYTES) {
                hash.mixLong(data.get(MEMORY_LONG, offset));
            }

            hash.mix((int) this.current.stackPointer.getValue());

            if (this.ownRandom) {
                this.random.contributeStateHash(hash, scope);
            }

            hash.mix(this.functions.size());

            for (ScriptHandles<?> handles : this.handlePools) {
                handles.contributeStateHash(hash);
            }

            return null;
        });
    }

    /**
     * Captures the state of the machine into a snapshot ({@link ScriptSnapshot#capture}).
     *
     * @param snapshot the snapshot
     * @throws IllegalStateException if the machine is closed, runs a call or waits for a restored snapshot
     */
    void captureSnapshot(@NotNull ScriptSnapshot snapshot) {
        this.execute(() -> {
            this.checkIdle();
            this.captureState(snapshot);

            return null;
        });
    }

    /**
     * Restores a snapshot ({@link ScriptSnapshot#restore}).
     *
     * @param snapshot the snapshot
     * @throws IllegalArgumentException if the snapshot is empty or its build, host functions or handle pools do not fit the machine
     * @throws IllegalStateException    if the machine is closed or runs a call
     */
    void restoreSnapshot(@NotNull ScriptSnapshot snapshot) {
        this.execute(() -> {
            this.checkNoCall();

            if (!snapshot.isCaptured()) {
                throw Exceptions.newIllegalArgumentException("The snapshot is empty");
            }

            if (snapshot.debuggable != this.settings.isDebuggable()) {
                throw Exceptions.newIllegalArgumentException("The snapshot is of a machine of the other QuickJS build");
            }

            if (snapshot.functionCount != this.functions.size() || snapshot.handleStates.size() != this.handlePools.size()) {
                throw Exceptions.newIllegalArgumentException("The snapshot holds {0} host functions and {1} handle pools, the machine {2} and {3}",
                                                             snapshot.functionCount, snapshot.handleStates.size(), this.functions.size(),
                                                             this.handlePools.size());
            }

            if ((snapshot.randomState != null) != this.ownRandom) {
                throw Exceptions.newIllegalArgumentException("The snapshot is of a machine with another kind of random generator");
            }

            this.restoreMemory(snapshot.memory, snapshot.memoryStart, snapshot.memorySize, snapshot.stackPointer);
            this.restoreRandomState(snapshot.randomState);

            for (int index = 0; index < this.handlePools.size(); index++) {
                this.handlePools.get(index).restoreState(snapshot.handleStates.get(index));
            }

            this.usable              = true;
            this.recoveryPointMarked = false;

            return null;
        });
    }

    /**
     * Reads a value from the linear memory.
     *
     * @param address the address of the value
     * @return the value
     */
    long readMemoryValue(long address) {
        return this.current.memory.getData().get(MEMORY_LONG, address);
    }

    /**
     * Converts a value to text.
     *
     * @param value the value
     * @return the text
     * @throws ScriptException if the conversion throws
     */
    @NotNull String readString(long value) throws ScriptException {
        String text = this.convertToString(value);

        if (text == null) {
            throw this.takeScriptException();
        }

        return text;
    }

    /**
     * Reads a borrowed value as a host value by the value rule of the class ({@link ScriptCall#findPlainValue}).
     *
     * @param value   the value
     * @param subject what the value is, the start of the message of a refusal
     * @return the host value, {@code null} for {@code undefined}
     * @throws ScriptException if the value is no plain value (a {@code TypeError} naming the reason) or the memory runs out
     */
    @Nullable Object readPlainValue(long value, @NotNull String subject) throws ScriptException {
        int tag = ScriptValueUtils.getTag(value);

        if (tag == ScriptValueUtils.TAG_INT) {
            return (int) value;
        }

        if (ScriptValueUtils.isFloat64(value)) {
            return ScriptPlainValueUtils.toHostNumber(ScriptValueUtils.getDouble(value));
        }

        if (tag == ScriptValueUtils.TAG_BOOL) {
            return (int) value != 0;
        }

        if (tag == ScriptValueUtils.TAG_NULL) {
            return ScriptNull.INSTANCE;
        }

        if (tag == ScriptValueUtils.TAG_UNDEFINED || tag == ScriptValueUtils.TAG_UNINITIALIZED) {
            return null;
        }

        if (ScriptValueUtils.isString(value)) {
            return this.readString(value);
        }

        MachineInstance target = this.current;
        long outputAddress = this.allocate(2L * Integer.BYTES);

        try {
            int status = (int) target.writePlainValue.call(value, outputAddress, outputAddress + Integer.BYTES);

            if (status == PLAIN_VALUE_EXCEPTION) {
                throw this.takeScriptException();
            }

            if (status != PLAIN_VALUE_WRITTEN) {
                throw ScriptException.newTypeError("{0} is not a plain value: it is or holds {1}", subject, ScriptPlainValueUtils.describeRefusal(status));
            }

            MemorySegment data = target.memory.getData();
            long bufferAddress = toAddress(data.get(MEMORY_INT, outputAddress));
            long bufferSize = Integer.toUnsignedLong(data.get(MEMORY_INT, outputAddress + Integer.BYTES));

            try {
                return ScriptPlainValueUtils.decode(data, bufferAddress, bufferSize);
            } finally {
                target.free.call(bufferAddress);
            }
        } finally {
            target.free.call(outputAddress);
        }
    }

    /**
     * @return {@code true} if the current thread is the machine's thread, {@code false} otherwise
     */
    boolean isMachineThread() {
        return this.executor.isCurrentThread();
    }

    /**
     * Queues a task for the machine's thread without waiting for it.
     *
     * @param task the task
     * @throws IllegalStateException if the machine is closed
     */
    void submit(@NotNull Runnable task) {
        if (this.closed) {
            throw Exceptions.newIllegalStateException("The script machine is closed");
        }

        this.executor.execute(task);
    }

    /**
     * @return the exports of the debug build of the current store
     * @throws IllegalStateException if the machine runs the release build
     */
    @NotNull ScriptDebugExports getDebugExports() {
        ScriptDebugExports exports = this.current.debugExports;

        if (exports == null) {
            throw Exceptions.newIllegalStateException("The script machine runs the release build");
        }

        return exports;
    }

    /**
     * Runs a call of the debugger outside a pause: a call from outside under the budget, or a nested call within a running call.
     *
     * @param <T>  the type of the result
     * @param body the call
     * @return the result of the call
     * @throws ScriptException       if the call throws, runs out of memory or budget, or traps
     * @throws IllegalStateException if the machine is closed or waits for a restored snapshot
     */
    <T> @Nullable T runDebuggerCall(@NotNull MachineTask<T, ScriptException> body) throws ScriptException {
        return this.runCall(body);
    }

    /**
     * Runs a pause of the running call on the machine's thread, keeping the fuel and the budget state of the call; the calls within the pause
     * ({@link #runPausedCall}) have budgets of their own and leave the pending jobs.
     *
     * @param pause the pause
     * @throws IllegalStateException if a call within the pause trapped, which traps the paused call
     */
    void runPause(@NotNull Runnable pause) {
        long fuel = this.current.instance.getFuel();
        String pausedBudgetMessage = this.budgetMessage;
        long pausedPolledSteps = this.polledSteps;
        long pausedUncatchableError = this.uncatchableError;
        int outerHostCallDepth = this.pausedHostCallDepth;

        this.uncatchableError    = ScriptValueUtils.UNDEFINED;
        this.pausedHostCallDepth = this.hostCallDepth;

        try {
            pause.run();
        } finally {
            if (this.uncatchableError != ScriptValueUtils.UNDEFINED) {
                this.current.freeValue.call(this.uncatchableError);
            }

            this.current.instance.setFuel(fuel);

            this.budgetMessage       = pausedBudgetMessage;
            this.polledSteps         = pausedPolledSteps;
            this.uncatchableError    = pausedUncatchableError;
            this.hostCallDepth       = this.pausedHostCallDepth;
            this.pausedHostCallDepth = outerHostCallDepth;
        }

        if (this.trapped) {
            throw Exceptions.newIllegalStateException("A call within a pause of the debugger trapped");
        }
    }

    /**
     * Runs a call within a pause: a new step count and the hard fuel limit, as a nested call that leaves the pending jobs.
     *
     * @param <T>  the type of the result
     * @param body the call
     * @return the result of the call
     * @throws ScriptException       if the call throws, runs out of memory or budget, or traps
     * @throws IllegalStateException if a call within the pause trapped
     */
    <T> @Nullable T runPausedCall(@NotNull MachineTask<T, ScriptException> body) throws ScriptException {
        if (this.trapped) {
            throw Exceptions.newIllegalStateException("A call within the pause trapped");
        }

        this.current.resetSteps.call();
        this.current.instance.setFuel(this.budget.getHardFuelLimit());

        this.polledSteps   = 0;
        this.budgetMessage = null;

        if (this.uncatchableError != ScriptValueUtils.UNDEFINED) {
            this.current.freeValue.call(this.uncatchableError);

            this.uncatchableError = ScriptValueUtils.UNDEFINED;
        }

        return this.runNestedCall(body);
    }

    /**
     * Compiles global code without running it within a call.
     *
     * @param fileName the file name of the code
     * @param source   the code
     * @return the first error that the compiler finds, or {@code null} if the code compiles
     * @throws ScriptException if the compiler runs out of memory
     */
    @Nullable ScriptSyntaxProblem compileOnly(@NotNull String fileName, @NotNull String source) throws ScriptException {
        MachineInstance target = this.current;
        byte[] sourceBytes = source.getBytes(StandardCharsets.UTF_8);
        long sourceAddress = this.writeText(sourceBytes);
        long fileNameAddress = this.writeText(fileName.getBytes(StandardCharsets.UTF_8));

        long result = target.evaluate.call(sourceAddress, sourceBytes.length, fileNameAddress, EVAL_TYPE_GLOBAL | EVAL_FLAG_COMPILE_ONLY,
                                           this.getJobMode());

        target.free.call(sourceAddress);
        target.free.call(fileNameAddress);

        if (ScriptValueUtils.getTag(result) == ScriptValueUtils.TAG_EXCEPTION) {
            return this.takeSyntaxProblem(fileName, source);
        }

        target.freeValue.call(result);

        return null;
    }

    /**
     * Evaluates global code within a call.
     *
     * @param fileName the file name of the code in error stacks
     * @param source   the code
     * @return the owned completion value
     * @throws ScriptException if the code throws or does not compile
     */
    long evaluateValue(@NotNull String fileName, @NotNull String source) throws ScriptException {
        MachineInstance target = this.current;
        byte[] sourceBytes = source.getBytes(StandardCharsets.UTF_8);
        long sourceAddress = this.writeText(sourceBytes);
        long fileNameAddress = this.writeText(fileName.getBytes(StandardCharsets.UTF_8));

        long result = target.evaluate.call(sourceAddress, sourceBytes.length, fileNameAddress, EVAL_TYPE_GLOBAL, this.getJobMode());

        target.free.call(sourceAddress);
        target.free.call(fileNameAddress);

        return this.checkResult(result);
    }

    /**
     * Calls a function with borrowed values within a call.
     *
     * @param function  the function
     * @param thisValue the {@code this} value
     * @param arguments the arguments
     * @return the owned result
     * @throws ScriptException if the function throws or is no function
     */
    long callValue(long function, long thisValue, long @NotNull [] arguments) throws ScriptException {
        MachineInstance target = this.current;
        long argumentAddress = arguments.length > 0 ? this.allocate((long) arguments.length * Long.BYTES) : NO_ADDRESS;

        for (int index = 0; index < arguments.length; index++) {
            target.memory.getData().set(MEMORY_LONG, argumentAddress + (long) index * Long.BYTES, arguments[index]);
        }

        long result = target.call.call(function, thisValue, arguments.length, argumentAddress, this.getJobMode());

        if (argumentAddress != NO_ADDRESS) {
            target.free.call(argumentAddress);
        }

        return this.checkResult(result);
    }

    /**
     * Reads a property of an object within a call.
     *
     * @param object the object
     * @param name   the name of the property
     * @return the owned value
     * @throws ScriptException if reading throws
     */
    long getPropertyOf(long object, @NotNull String name) throws ScriptException {
        return this.checkResult(this.getPropertyValue(object, name));
    }

    /**
     * Reads an element of an object within a call.
     *
     * @param object the object
     * @param index  the index of the element
     * @return the owned value
     * @throws ScriptException if reading throws
     */
    long getIndexOf(long object, int index) throws ScriptException {
        return this.checkResult(this.current.getIndex.call(object, index));
    }

    /**
     * @return the owned global object
     */
    long getGlobalValue() {
        return this.current.getGlobalObject.call();
    }

    /**
     * Converts a host value as {@link #call} converts its arguments, within a call.
     *
     * @param value the host value
     * @return the owned script value
     * @throws ScriptException          if the memory runs out
     * @throws IllegalArgumentException if scripts do not accept the value
     */
    long toValue(@Nullable Object value) throws ScriptException {
        return this.toScriptValue(prepareHostValue(value));
    }

    long dupValue(long value) {
        return this.current.dupValue.call(value);
    }

    void freeValue(long value) {
        this.current.freeValue.call(value);
    }

    /**
     * Copies text into a new buffer of the linear memory with a zero byte after it, which {@link #freeMemory} frees.
     */
    long writeMemoryText(byte @NotNull [] bytes) {
        return this.writeText(bytes);
    }

    void freeMemory(long address) {
        this.current.free.call(address);
    }

    /**
     * Reads UTF-8 text from the linear memory.
     */
    @NotNull String readMemoryText(long address, int length) {
        return new String(this.current.memory.getData().asSlice(address, length).toArray(ValueLayout.JAVA_BYTE), StandardCharsets.UTF_8);
    }

    /**
     * Takes the pending exception of a result that is one, as the call's {@link ScriptException}.
     */
    long checkResult(long result) throws ScriptException {
        if (ScriptValueUtils.getTag(result) == ScriptValueUtils.TAG_EXCEPTION) {
            throw this.takeScriptException();
        }

        return result;
    }

    /**
     * Runs a task on the machine's thread and waits for it without being interruptible; a task of the machine's own thread runs at once.
     */
    private <T, E extends Exception> T execute(@NotNull MachineTask<T, E> task) throws E {
        if (this.closed) {
            throw Exceptions.newIllegalStateException("The script machine is closed");
        }

        return this.executor.call(task::run);
    }

    private @NotNull MachineInstance createInitializedInstance() {
        MachineInstance instance = new MachineInstance(this.module);

        try {
            instance.initialize(this.settings);
        } catch (RuntimeException | Error failure) {
            instance.close();

            throw failure;
        }

        return instance;
    }

    private void checkNoCall() {
        if (this.depth > 0) {
            throw Exceptions.newIllegalStateException("The script machine runs a call");
        }
    }

    private void checkIdle() {
        this.checkNoCall();

        if (!this.usable) {
            throw Exceptions.newIllegalStateException("The script machine trapped without a recovery point: restore a snapshot first");
        }
    }

    /**
     * @return the job flag of the running call for the build: a call from outside drains the pending jobs, a nested call leaves them to it
     */
    private int getJobMode() {
        return this.depth == 1 ? RUN_JOBS : LEAVE_JOBS;
    }

    /**
     * Runs a call on the machine's thread: a call from outside under the budget and the recovery point, a nested call of a host function
     * within the call that runs it.
     */
    private <T> @Nullable T runCall(@NotNull MachineTask<T, ScriptException> body) throws ScriptException {
        return this.execute(() -> {
            if (!this.usable) {
                throw Exceptions.newIllegalStateException("The script machine trapped without a recovery point: restore a snapshot first");
            }

            return this.depth > 0 ? this.runNestedCall(body) : this.runOutermostCall(body);
        });
    }

    private @Nullable Void defineGlobalFunction(@NotNull String name, int argumentCount, @NotNull ScriptFunction function) throws ScriptException {
        MachineInstance target = this.current;
        byte[] nameBytes = name.getBytes(StandardCharsets.UTF_8);
        long nameAddress = this.writeText(nameBytes);

        long value = target.newFunction.call(nameAddress, this.functions.size(), argumentCount);

        if (ScriptValueUtils.getTag(value) == ScriptValueUtils.TAG_EXCEPTION) {
            target.free.call(nameAddress);

            throw this.takeScriptException();
        }

        long global = target.getGlobalObject.call();
        long status = target.setProperty.call(global, nameAddress, nameBytes.length, value);

        target.freeValue.call(global);
        target.free.call(nameAddress);

        if (status < 0) {
            throw this.takeScriptException();
        }

        this.functions.add(function);
        this.functionNames.add(name);

        this.recoveryPointMarked = false;

        return null;
    }

    private <T> @Nullable T runNestedCall(@NotNull MachineTask<T, ScriptException> body) throws ScriptException {
        this.depth++;

        try {
            return body.run();
        } catch (WasmtimeException exception) {
            this.trapped = true;

            this.recordHostFailure(exception);

            throw new ScriptTrapException(exception.getMessage(), isOutOfFuel(exception), false, null);
        } finally {
            this.depth--;
        }
    }

    private <T> @Nullable T runOutermostCall(@NotNull MachineTask<T, ScriptException> body) throws ScriptException {
        if (this.settings.isRecoveryPointPerCall()) {
            this.captureState(this.recoveryPoint);

            this.recoveryPointMarked = true;
        }

        ScriptBudget callBudget = this.budget;

        this.current.resetSteps.call();
        this.current.instance.setFuel(callBudget.getHardFuelLimit());

        this.polledSteps   = 0;
        this.budgetMessage = null;
        this.trapped       = false;
        this.hostFailure   = null;
        this.depth         = 1;

        T result = null;
        ScriptException failure = null;
        WasmtimeException trap = null;

        try {
            if (this.debugger != null) {
                this.debugger.onCallStarted();
            }

            result = body.run();
        } catch (ScriptException exception) {
            failure = exception;
        } catch (WasmtimeException exception) {
            trap = exception;
        } finally {
            this.depth               = 0;
            this.hostCallDepth       = 0;
            this.pausedHostCallDepth = 0;
            this.uncatchableError    = ScriptValueUtils.UNDEFINED;

            if (this.debugger != null && trap == null && !this.trapped) {
                this.debugger.onCallEnded();
            }
        }

        long fuel = callBudget.getHardFuelLimit() - this.current.instance.getFuel();

        this.current.instance.setFuel(ScriptBudget.UNLIMITED_FUEL);

        if (trap != null || this.trapped) {
            this.lastCallUsage = new ScriptCallUsage(this.polledSteps, fuel, callBudget);

            throw this.recoverFromTrap(trap);
        }

        this.lastCallUsage = new ScriptCallUsage(this.current.getSteps.call(), fuel, callBudget);

        if (failure != null) {
            throw failure;
        }

        return result;
    }

    private @NotNull ScriptTrapException recoverFromTrap(@Nullable WasmtimeException trap) {
        Throwable failure = this.hostFailure;
        Throwable reported = trap != null ? trap : failure;
        Throwable cause = failure instanceof WasmtimeException ? null : failure;
        boolean outOfFuel = isOutOfFuel(trap) || isOutOfFuel(failure);
        String message = outOfFuel ? "The call used up its hard fuel limit"
                                   : "The script code trapped: " + (reported != null ? reported.getMessage() : null);

        boolean recovered = this.recoveryPointMarked;

        if (recovered) {
            this.restoreMemory(this.recoveryPoint.memory, this.recoveryPoint.memoryStart, this.recoveryPoint.memorySize,
                               this.recoveryPoint.stackPointer);
            this.restoreRandomState(this.recoveryPoint.randomState);

            for (int index = 0; index < this.handlePools.size(); index++) {
                this.handlePools.get(index).restoreState(this.recoveryPoint.handleStates.get(index));
            }
        } else {
            this.usable = false;
        }

        this.hostFailure = null;
        this.trapped     = false;

        return new ScriptTrapException(message, outOfFuel, recovered, cause);
    }

    private void readState(@NotNull StateSnapshotReader reader) throws IOException {
        if (reader.readBoolean() != this.settings.isDebuggable()) {
            throw Exceptions.newIOException("The state snapshot holds the state of a machine of the other QuickJS build.");
        }

        byte[] memory = reader.readByteArray();
        int stackPointer = reader.readInt();
        RandomState randomState = this.ownRandom ? RandomState.of(reader.readIntArray()) : null;
        int functionCount = reader.readInt();
        int poolCount = reader.readInt();

        int memoryStart = (int) this.current.stackHigh;
        long size = (long) memoryStart + memory.length;

        if (size < this.initialMemorySize || size % WasmtimeMemory.PAGE_SIZE != 0 || size > Integer.MAX_VALUE) {
            throw Exceptions.newIOException("The state snapshot holds a script memory of {0} bytes, not whole pages of at least {1} bytes.", size,
                                            this.initialMemorySize);
        }

        if (stackPointer < 0 || stackPointer > this.current.stackHigh) {
            throw Exceptions.newIOException("The state snapshot holds the stack pointer {0} outside the stack.", stackPointer);
        }

        if (functionCount != this.functions.size() || poolCount != this.handlePools.size()) {
            throw Exceptions.newIOException("The state snapshot holds {0} host functions and {1} handle pools, the machine {2} and {3}.",
                                            functionCount, poolCount, this.functions.size(), this.handlePools.size());
        }

        for (ScriptHandles<?> handles : this.handlePools) {
            handles.readSnapshot(reader);
        }

        try {
            this.restoreRandomState(randomState);
        } catch (IllegalArgumentException exception) {
            throw Exceptions.newIOException(exception, "The state snapshot holds no random state of the machine's generator.");
        }

        try {
            this.restoreMemory(memory, memoryStart, (int) size, stackPointer);
        } catch (WasmtimeException exception) {
            throw Exceptions.newIOException(exception, "The state snapshot holds a script memory of {0} bytes, more than a machine holds.", size);
        }

        this.usable              = true;
        this.recoveryPointMarked = false;
    }

    private void captureState(@NotNull ScriptSnapshot snapshot) {
        MemorySegment data = this.current.memory.getData();
        int size = (int) data.byteSize();
        int start = (int) this.current.stackHigh;

        if (snapshot.memory.length < size - start) {
            snapshot.memory = new byte[size - start];
        }

        MemorySegment.copy(data, ValueLayout.JAVA_BYTE, start, snapshot.memory, 0, size - start);

        snapshot.memoryStart  = start;
        snapshot.memorySize   = size;
        snapshot.stackPointer = (int) this.current.stackPointer.getValue();
        snapshot.debuggable   = this.settings.isDebuggable();

        snapshot.randomState = this.ownRandom ? this.random.saveState() : null;

        snapshot.functionCount = this.functions.size();

        while (snapshot.handleStates.size() > this.handlePools.size()) {
            snapshot.handleStates.removeLast();
        }

        while (snapshot.handleStates.size() < this.handlePools.size()) {
            snapshot.handleStates.add(new ScriptHandles.State());
        }

        for (int index = 0; index < this.handlePools.size(); index++) {
            this.handlePools.get(index).captureState(snapshot.handleStates.get(index));
        }
    }

    /**
     * Restores the state of the machine's own random generator; the state is {@code null} for a generator of the settings.
     *
     * @throws IllegalArgumentException if the state is no state of the machine's own generator
     */
    private void restoreRandomState(@Nullable RandomState state) {
        if (state != null) {
            this.random.restoreState(state);
        }
    }

    /**
     * Restores the linear memory from the address {@code start} on and the stack pointer: in place when the memory is not larger than the
     * restored one, else in the spare store, which becomes the current one while a new spare store is made. A failed restore keeps the spare
     * store.
     */
    private void restoreMemory(byte @NotNull [] memory, int start, int size, int stackPointer) {
        MachineInstance target = this.current;

        if (target.memory.getSize() > size) {
            MachineInstance unused = this.spare;

            target     = unused != null ? unused : new MachineInstance(this.module);
            this.spare = null;
        }

        try {
            long targetSize = target.memory.getSize();

            if (targetSize > size) {
                throw Exceptions.newIllegalArgumentException("The script memory of {0} bytes is smaller than a new one", size);
            }

            if (targetSize < size) {
                target.memory.grow((size - targetSize) / WasmtimeMemory.PAGE_SIZE);
            }
        } catch (RuntimeException | Error failure) {
            if (target != this.current) {
                this.spare = target;
            }

            throw failure;
        }

        MemorySegment.copy(memory, 0, target.memory.getData(), ValueLayout.JAVA_BYTE, start, size - start);
        target.stackPointer.setValue(stackPointer);

        if (this.debugger != null) {
            this.debugger.onMemoryRestored();
        }

        if (target != this.current) {
            this.current.close();

            this.current = target;
            this.spare   = new MachineInstance(this.module);
        }
    }

    private @Nullable WasmtimeHostFunction resolveImport(@NotNull WasmtimeImport hostImport) {
        return switch (hostImport.getModuleName() + '.' + hostImport.getName()) {
            case "sc4j.call_function" -> this::callHostFunction;
            case "sc4j.interrupt" -> slots -> slots.set(ValueLayout.JAVA_INT, 0, this.pollInterrupt(slots.get(ValueLayout.JAVA_LONG, 0)));
            case "sc4j.date_now" -> this.guardHostFunction(slots -> slots.set(ValueLayout.JAVA_LONG, 0, this.settings.getClock().getMillis()));
            case "sc4j.next_random" -> this.guardHostFunction(slots -> slots.set(ValueLayout.JAVA_LONG, 0, this.drawRandomFraction()));
            case "sc4j.debug_pause" -> this.debugger != null ? this.guardHostFunction(this.debugger::pause) : null;
            case "sc4j.debug_skip_file" -> this.debugger != null ? this.guardHostFunction(this.debugger::readSkippedFile) : null;
            case "wasi_snapshot_preview1.clock_time_get" -> slots -> slots.set(ValueLayout.JAVA_INT, 0, WASI_ERRNO_NOSYS);
            case "wasi_snapshot_preview1.fd_close", "wasi_snapshot_preview1.fd_fdstat_get", "wasi_snapshot_preview1.fd_seek",
                 "wasi_snapshot_preview1.fd_write" -> slots -> slots.set(ValueLayout.JAVA_INT, 0, WASI_ERRNO_BADF);
            default -> null;
        };
    }

    private @NotNull WasmtimeHostFunction guardHostFunction(@NotNull WasmtimeHostFunction function) {
        return slots -> {
            try {
                function.call(slots);
            } catch (RuntimeException | Error failure) {
                this.recordHostFailure(failure);

                throw failure;
            }
        };
    }

    private void recordHostFailure(@NotNull Throwable failure) {
        if (this.hostFailure == null) {
            this.hostFailure = failure;
        }
    }

    /**
     * Runs the host function of a script's call: the slots hold the function index, the {@code this} value, the argument count and the address
     * of the arguments, and receive the result. An error that no catch of the script stops and that a nested call of the function met ends
     * the calling script too, whatever the function returns or throws; a nested call that trapped traps the calling script at once.
     */
    private void callHostFunction(@NotNull MemorySegment slots) {
        int functionIndex = slots.get(ValueLayout.JAVA_INT, 0);
        int argumentCount = slots.get(ValueLayout.JAVA_INT, 2 * WasmtimeLibrary.SLOT_SIZE);
        long argumentAddress = toAddress(slots.get(ValueLayout.JAVA_INT, 3 * WasmtimeLibrary.SLOT_SIZE));

        ScriptCall call = new ScriptCall(this, this.functionNames.get(functionIndex), argumentAddress, argumentCount);

        long result;

        this.hostCallDepth++;

        try {
            result = this.toScriptValue(prepareHostValue(this.functions.get(functionIndex).call(call)));
        } catch (ScriptTrapException exception) {
            this.recordHostFailure(exception);

            throw Exceptions.newIllegalStateException(exception, "A nested call of {0} trapped", call.getFunctionName());
        } catch (ScriptException exception) {
            result = this.hasUncatchableError() ? ScriptValueUtils.UNDEFINED : this.throwScriptError(exception);
        } catch (ScriptRefusalException refusal) {
            result = this.hasUncatchableError() ? ScriptValueUtils.UNDEFINED : this.throwRefusal(refusal);
        } catch (RuntimeException | Error failure) {
            this.recordHostFailure(failure);

            throw failure;
        } finally {
            this.hostCallDepth--;
        }

        if (this.trapped) {
            throw Exceptions.newIllegalStateException("A nested call of {0} trapped", call.getFunctionName());
        }

        slots.set(ValueLayout.JAVA_LONG, 0, this.passUncatchableError(result));
    }

    private boolean hasUncatchableError() {
        return this.uncatchableError != ScriptValueUtils.UNDEFINED && !this.trapped;
    }

    /**
     * Keeps an error that no catch of the script stops, which a nested call of a host function met, for the calling script.
     */
    private void keepUncatchableError(long error) {
        if (this.uncatchableError != ScriptValueUtils.UNDEFINED) {
            this.current.freeValue.call(this.uncatchableError);
        }

        this.uncatchableError = error;
    }

    /**
     * Returns the result of a host function, or frees it and throws the kept error that no catch of the script stops in the calling script.
     */
    private long passUncatchableError(long result) {
        if (!this.hasUncatchableError()) {
            return result;
        }

        MachineInstance target = this.current;
        long error = this.uncatchableError;

        this.uncatchableError = ScriptValueUtils.UNDEFINED;

        target.freeValue.call(result);

        return target.throwValue.call(error);
    }

    /**
     * Answers a check of the running code at the given steps: {@code 1} to end it with an error that no catch of the script stops once the
     * call reached its step limit or used up its soft fuel limit, {@code 0} to go on.
     */
    private int pollInterrupt(long steps) {
        this.polledSteps = steps;

        if (this.debugger != null) {
            this.debugger.onPoll();
        }

        ScriptBudget callBudget = this.budget;

        if (this.budgetMessage == null) {
            if (steps >= callBudget.getStepLimit()) {
                this.budgetMessage = STEP_LIMIT_MESSAGE;
            } else if (callBudget.getSoftFuelLimit() != ScriptBudget.UNLIMITED_FUEL &&
                       callBudget.getHardFuelLimit() - this.current.instance.getFuel() >= callBudget.getSoftFuelLimit()) {
                this.budgetMessage = SOFT_FUEL_LIMIT_MESSAGE;
            }
        }

        return this.budgetMessage != null ? 1 : 0;
    }

    /**
     * Draws the random bits of one {@code Math.random()}: {@value #RANDOM_FRACTION_BITS} bits of the generator
     * ({@link DeterministicRandom#nextBits}), as the high bits of a {@code long}.
     */
    private long drawRandomFraction() {
        return this.random.nextBits(RANDOM_FRACTION_BITS) << Long.SIZE - RANDOM_FRACTION_BITS;
    }

    /**
     * Converts a host value that {@link #prepareHostValue} gave to an owned script value.
     */
    private long toScriptValue(@Nullable Object value) throws ScriptException {
        return switch (value) {
            case null -> ScriptValueUtils.UNDEFINED;
            case ScriptNull ignored -> ScriptValueUtils.NULL;
            case Integer number -> ScriptValueUtils.newInt(number);
            case Short number -> ScriptValueUtils.newInt(number);
            case Byte number -> ScriptValueUtils.newInt(number);
            case Long number -> number == number.intValue() ? ScriptValueUtils.newInt(number.intValue()) : ScriptValueUtils.newDouble(number);
            case Double number -> ScriptValueUtils.newDouble(number);
            case Float number -> ScriptValueUtils.newDouble(number);
            case Boolean flag -> ScriptValueUtils.newBoolean(flag);
            case String text -> this.newStringValue(text);
            case byte[] plainValue -> this.newPlainValue(plainValue);
            default -> throw Exceptions.newIllegalArgumentException("Scripts do not accept a value of {0}", value.getClass().getName());
        };
    }

    /**
     * Evaluates global code in the current store and returns the owned result, an exception result if the code throws.
     */
    private long evaluateGlobal(@NotNull String fileName, @NotNull String source) {
        MachineInstance target = this.current;
        byte[] sourceBytes = source.getBytes(StandardCharsets.UTF_8);
        long sourceAddress = this.writeText(sourceBytes);
        long fileNameAddress = this.writeText(fileName.getBytes(StandardCharsets.UTF_8));

        long result = target.evaluate.call(sourceAddress, sourceBytes.length, fileNameAddress, EVAL_TYPE_GLOBAL, this.getJobMode());

        target.free.call(sourceAddress);
        target.free.call(fileNameAddress);

        return result;
    }

    /**
     * Converts an owned result to a host value by the value rule of the class and frees it; an exception result becomes the thrown
     * {@link ScriptException}.
     */
    private @Nullable Object takeResult(long result, @NotNull String subject) throws ScriptException {
        if (ScriptValueUtils.getTag(result) == ScriptValueUtils.TAG_EXCEPTION) {
            throw this.takeScriptException();
        }

        try {
            return this.readPlainValue(result, subject);
        } finally {
            this.current.freeValue.call(result);
        }
    }

    /**
     * Takes the pending exception of the context and turns it into the {@link ScriptException} of the call.
     */
    @NotNull ScriptException takeScriptException() {
        MachineInstance target = this.current;
        long exception = target.takeException.call();
        boolean uncatchable = target.isUncatchable.call(exception) != 0;
        boolean kept = uncatchable && this.hostCallDepth > this.pausedHostCallDepth;

        String budgetFailure = this.budgetMessage;

        if (budgetFailure != null) {
            this.releaseException(exception, kept);

            return new ScriptBudgetException(budgetFailure);
        }

        String message = this.convertToString(exception);

        if (message == null) {
            this.discardException();

            message = UNKNOWN_EXCEPTION;
        }

        String errorName = this.readStringProperty(exception, NAME_PROPERTY);
        String errorMessage = this.readStringProperty(exception, MESSAGE_PROPERTY);
        String stack = ScriptValueUtils.getTag(exception) == ScriptValueUtils.TAG_OBJECT ? this.readStringProperty(exception, STACK_PROPERTY)
                                                                                         : this.findThrownStack(exception);

        this.releaseException(exception, kept);

        return uncatchable ? new ScriptMemoryException(errorName, errorMessage, message, stack)
                           : new ScriptException(errorName, errorMessage, message, stack, null);
    }

    /**
     * Takes the pending exception of a compile-only evaluation: a compile error becomes the {@link ScriptSyntaxProblem} of the code, an error
     * that no catch of the script stops the thrown {@link ScriptException}.
     */
    private @NotNull ScriptSyntaxProblem takeSyntaxProblem(@NotNull String fileName, @NotNull String source) throws ScriptException {
        MachineInstance target = this.current;
        long exception = target.takeException.call();

        if (this.budgetMessage != null || target.isUncatchable.call(exception) != 0) {
            target.throwValue.call(exception);

            throw this.takeScriptException();
        }

        String errorName = this.readStringProperty(exception, NAME_PROPERTY);
        String message = this.readStringProperty(exception, MESSAGE_PROPERTY);
        String stack = this.readStringProperty(exception, STACK_PROPERTY);

        target.freeValue.call(exception);

        return ScriptSyntaxProblem.create(errorName != null ? errorName : ScriptErrorType.ERROR.getName(), message != null ? message : "", stack,
                                          fileName, source);
    }

    /**
     * Reads a string property of a thrown value.
     *
     * @param object the thrown value
     * @param name   the name of the property
     * @return the text, or {@code null} if the value is no object or the property is no string or cannot be read
     */
    private @Nullable String readStringProperty(long object, @NotNull String name) {
        if (ScriptValueUtils.getTag(object) != ScriptValueUtils.TAG_OBJECT) {
            return null;
        }

        long value = this.getPropertyValue(object, name);
        String text = ScriptValueUtils.isString(value) ? this.convertToString(value) : null;

        if (ScriptValueUtils.getTag(value) == ScriptValueUtils.TAG_EXCEPTION || text == null && ScriptValueUtils.isString(value)) {
            this.discardException();
        }

        this.current.freeValue.call(value);

        return text;
    }

    /**
     * Finds the stack of a thrown value that is no object, which the machine records for the last such value a script threw.
     *
     * @param value the thrown value
     * @return the stack, or {@code null} if the value is not the last one
     */
    @Nullable String findThrownStack(long value) {
        long stack = this.current.getThrownStack.call(value);
        String text = ScriptValueUtils.isString(stack) ? this.convertToString(stack) : null;

        if (text == null && ScriptValueUtils.isString(stack)) {
            this.discardException();
        }

        this.current.freeValue.call(stack);

        return text;
    }

    /**
     * Frees a taken exception, or keeps it for the calling script if no catch of the script stops it.
     */
    private void releaseException(long exception, boolean uncatchable) {
        if (uncatchable) {
            this.keepUncatchableError(exception);
        } else {
            this.current.freeValue.call(exception);
        }
    }

    private void discardException() {
        MachineInstance target = this.current;

        target.freeValue.call(target.takeException.call());
    }

    /**
     * Throws the error of a host function's exception in the running script, of the type of its error name with its error message, or an
     * {@code Error} with its message for any other name or none, and returns the exception value for the host function to return.
     */
    private long throwScriptError(@NotNull ScriptException exception) {
        ScriptErrorType type = ScriptErrorType.find(exception.findErrorName());
        String errorMessage = exception.findErrorMessage();
        String message = type != null && errorMessage != null ? errorMessage : String.valueOf(exception.getMessage());

        return this.throwError(type != null ? type : ScriptErrorType.ERROR, message);
    }

    /**
     * Throws the error of a refusal in the running script and returns the exception value for the host function to return. If assigning a
     * property fails, the error of the assignment is thrown instead. An error that no catch of the script stops gets no properties.
     */
    private long throwRefusal(@NotNull ScriptRefusalException refusal) {
        MachineInstance target = this.current;
        long result = this.throwError(refusal.getErrorType(), String.valueOf(refusal.getMessage()));

        if (refusal.getProperties().isEmpty()) {
            return result;
        }

        long error = target.takeException.call();

        if (target.isUncatchable.call(error) != 0) {
            return target.throwValue.call(error);
        }

        try {
            for (Map.Entry<String, Object> property : refusal.getProperties().entrySet()) {
                if (!this.setPropertyValue(error, property.getKey(), this.toScriptValue(prepareHostValue(property.getValue())))) {
                    target.freeValue.call(error);

                    return result;
                }
            }
        } catch (ScriptException exception) {
            target.freeValue.call(error);

            return this.hasUncatchableError() ? ScriptValueUtils.UNDEFINED : this.throwScriptError(exception);
        }

        return target.throwValue.call(error);
    }

    /**
     * Throws a new error in the running script and returns the exception value for the host function to return.
     */
    private long throwError(@NotNull ScriptErrorType type, @NotNull String message) {
        MachineInstance target = this.current;
        byte[] bytes = message.getBytes(StandardCharsets.UTF_8);
        long address = this.writeText(bytes);
        long result = target.throwError.call(type.getCode(), address, bytes.length);

        target.free.call(address);

        return result;
    }

    /**
     * Converts a value to text with the script's {@code String} conversion.
     *
     * @return the text, or {@code null} if the conversion threw, whose exception is then pending
     */
    private @Nullable String convertToString(long value) {
        MachineInstance target = this.current;
        long lengthAddress = this.allocate(Integer.BYTES);

        try {
            long text = toAddress(target.convertToString.call(value, lengthAddress));

            if (text == NO_ADDRESS) {
                return null;
            }

            MemorySegment data = target.memory.getData();
            int length = data.get(MEMORY_INT, lengthAddress);
            String result = new String(data.asSlice(text, length).toArray(ValueLayout.JAVA_BYTE), StandardCharsets.UTF_8);

            target.freeString.call(text);

            return result;
        } finally {
            target.free.call(lengthAddress);
        }
    }

    private long newStringValue(@NotNull String text) throws ScriptException {
        MachineInstance target = this.current;
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        long address = this.writeText(bytes);
        long value = target.newString.call(address, bytes.length);

        target.free.call(address);

        if (ScriptValueUtils.getTag(value) == ScriptValueUtils.TAG_EXCEPTION) {
            throw this.takeScriptException();
        }

        return value;
    }

    /**
     * Creates the owned script value of the bytes of a plain value: arrays and plain objects with their own data properties.
     */
    private long newPlainValue(byte @NotNull [] bytes) throws ScriptException {
        MachineInstance target = this.current;
        long address = this.allocate(bytes.length);

        MemorySegment.copy(bytes, 0, target.memory.getData(), ValueLayout.JAVA_BYTE, address, bytes.length);

        long value = target.readPlainValue.call(address, bytes.length);

        target.free.call(address);

        if (ScriptValueUtils.getTag(value) == ScriptValueUtils.TAG_EXCEPTION) {
            throw this.takeScriptException();
        }

        return value;
    }

    /**
     * Frees the function of a call from outside, its first converted arguments and their buffer.
     */
    private void releaseCall(long function, long @NotNull [] values, int count, long argumentAddress) {
        MachineInstance target = this.current;

        for (int index = 0; index < count; index++) {
            target.freeValue.call(values[index]);
        }

        if (argumentAddress != NO_ADDRESS) {
            target.free.call(argumentAddress);
        }

        target.freeValue.call(function);
    }

    private long getPropertyValue(long object, @NotNull String name) {
        MachineInstance target = this.current;
        byte[] bytes = name.getBytes(StandardCharsets.UTF_8);
        long address = this.writeText(bytes);
        long value = target.getProperty.call(object, address, bytes.length);

        target.free.call(address);

        return value;
    }

    /**
     * Assigns a property of an object and frees the value.
     *
     * @return {@code true} if the assignment did not throw, {@code false} if its exception is pending
     */
    private boolean setPropertyValue(long object, @NotNull String name, long value) {
        MachineInstance target = this.current;
        byte[] bytes = name.getBytes(StandardCharsets.UTF_8);
        long address = this.writeText(bytes);
        long status = target.setProperty.call(object, address, bytes.length, value);

        target.free.call(address);

        return status >= 0;
    }

    /**
     * Copies text into a new buffer of the linear memory with a zero byte after it.
     */
    private long writeText(byte @NotNull [] bytes) {
        long address = this.allocate(bytes.length + 1L);

        MemorySegment data = this.current.memory.getData();

        MemorySegment.copy(bytes, 0, data, ValueLayout.JAVA_BYTE, address, bytes.length);
        data.set(ValueLayout.JAVA_BYTE, address + bytes.length, (byte) 0);

        return address;
    }

    private long allocate(long size) {
        long address = toAddress(this.current.allocate.call(size));

        if (address == NO_ADDRESS) {
            throw Exceptions.newIllegalStateException("The script memory has no room for {0} bytes", size);
        }

        return address;
    }


    /**
     * Stops the machine's thread and frees its stores. A host function cannot close its own machine.
     *
     * @throws IllegalStateException if a host function of the machine calls it
     */
    @Override
    public void close() {
        if (this.closed) {
            return;
        }

        if (this.executor.isCurrentThread()) {
            throw Exceptions.newIllegalStateException("A host function cannot close its own machine");
        }

        if (this.debugger != null) {
            this.debugger.abortPause();
        }

        try {
            this.execute(() -> {
                MachineInstance unused = this.spare;

                this.spare = null;

                if (unused != null) {
                    unused.close();
                }

                this.current.close();

                return null;
            });
        } finally {
            this.closed = true;

            this.executor.close();
            this.runtime.releaseMachine();
        }
    }
}
