package org.fogofwarlabs.sc4j.engine.script;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.script.wasmtime.*;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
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
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Runs scripts in one QuickJS runtime and context: the QuickJS build in a wasmtime store of its own, whose linear memory holds the whole
 * script heap. The owner evaluates code ({@link #evaluate}), calls global functions ({@link #call}) and gives scripts host functions
 * ({@link #defineFunction}) and host objects by handle ({@link #createHandles}).
 * <p>
 * Determinism: the same calls with the same arguments give the same results, memory and fuel on every machine of the same settings, on
 * every platform. A call from outside drains the pending jobs (promise reactions) before it returns; a nested call of a host function
 * leaves them to it.
 * <p>
 * Thread: every call runs on the machine's own thread, whose stack holds the native stack of the Wasm code, so that a deep recursion always
 * ends with the script's own {@code RangeError} and never on the native stack limit; on Windows the thread commits its stack at its start.
 * The caller waits for the call. A host function runs on the machine's thread and may call the machine again; nothing else may call the
 * machine while a call runs.
 * <p>
 * Budget ({@link #setFuelLimits}): a call that uses up its soft fuel limit is ended cleanly ({@link ScriptBudgetException}); one that uses up
 * its hard fuel limit traps ({@link ScriptTrapException}). The fuel of a call counts the Wasm instructions from its start to its return,
 * nested calls of its host functions included.
 * <p>
 * State: a snapshot holds the whole script state ({@link #captureSnapshot()}, {@link #restoreSnapshot}); a restore of a snapshot with the
 * same memory size copies the memory in place, one with a smaller size goes into a spare store that the machine keeps ready, because a Wasm
 * memory never shrinks. The machine is a part of a game's state snapshot ({@link SnapshotContributor}) and state hash
 * ({@link StateHashContributor}): the hash covers the memory above the stack of the Wasm code, which holds nothing between calls.
 */
public final class ScriptMachine implements SnapshotContributor, StateHashContributor, AutoCloseable {
    /**
     * The fuel limit that ends no call.
     */
    public static final long UNLIMITED_FUEL = Long.MAX_VALUE;

    /**
     * The stack size of the machine's thread: the native stack of the Wasm code and room for the host frames around it.
     */
    private static final long THREAD_STACK_SIZE = WasmtimeEngine.MAX_WASM_STACK_SIZE + 16L * 1024 * 1024;
    private static final @NotNull String THREAD_NAME_PREFIX = "sc4j-script-machine-";

    private static final int WASI_ERRNO_BADF = 8;
    private static final int WASI_ERRNO_NOSYS = 52;

    private static final int EVAL_TYPE_GLOBAL = 0;
    private static final int RUN_JOBS = 1;
    private static final int LEAVE_JOBS = 0;
    private static final int MAX_FUNCTION_INDEX = Short.MAX_VALUE;
    private static final long INITIALIZED = 0;
    private static final long NO_ADDRESS = 0;
    private static final long ADDRESS_MASK = 0xFFFFFFFFL;

    private static final @NotNull ValueLayout.OfLong MEMORY_LONG = ValueLayout.JAVA_LONG_UNALIGNED.withOrder(ByteOrder.LITTLE_ENDIAN);
    private static final @NotNull ValueLayout.OfInt MEMORY_INT = ValueLayout.JAVA_INT_UNALIGNED.withOrder(ByteOrder.LITTLE_ENDIAN);

    private static final long SPLIT_MIX_INCREMENT = 0x9E3779B97F4A7C15L;
    private static final long SPLIT_MIX_FIRST_MULTIPLIER = 0xBF58476D1CE4E5B9L;
    private static final long SPLIT_MIX_SECOND_MULTIPLIER = 0x94D049BB133111EBL;
    private static final int SPLIT_MIX_FIRST_SHIFT = 30;
    private static final int SPLIT_MIX_SECOND_SHIFT = 27;
    private static final int SPLIT_MIX_THIRD_SHIFT = 31;

    private static final @NotNull String STACK_PROPERTY = "stack";
    private static final @NotNull String UNKNOWN_EXCEPTION = "The script threw a value without a text";

    private static final @NotNull AtomicInteger THREAD_NUMBERS = new AtomicInteger();

    /**
     * Represents a piece of work of the machine's thread.
     *
     * @param <T> the type of the result
     * @param <E> the type of the checked exception
     */
    @FunctionalInterface
    private interface MachineTask<T, E extends Exception> {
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
        private final @NotNull WasmtimeFunction throwError;
        private final @NotNull WasmtimeFunction throwValue;

        MachineInstance(@NotNull WasmtimeModule module) {
            this.instance = new WasmtimeInstance(module, ScriptMachine.this::resolveImport, UNLIMITED_FUEL);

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
                this.throwError      = this.instance.getFunction("sc4j_throw_error");
                this.throwValue      = this.instance.getFunction("sc4j_throw_value");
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

    private static void checkHostValue(@Nullable Object value) {
        if (value != null && !(value instanceof Integer || value instanceof Short || value instanceof Byte || value instanceof Long ||
                               value instanceof Double || value instanceof Float || value instanceof Boolean || value instanceof String)) {
            throw Exceptions.newIllegalArgumentException("Scripts cannot take a value of {0}", value.getClass().getName());
        }
    }


    private final @NotNull ScriptRuntime runtime;
    private final @NotNull ScriptMachineSettings settings;

    private final @NotNull ExecutorService executor;
    private volatile @Nullable Thread thread;

    private final @NotNull List<@NotNull ScriptFunction> functions;
    private final @NotNull List<@NotNull String> functionNames;
    private final @NotNull List<@NotNull ScriptHandles<?>> handlePools;

    private @NotNull MachineInstance current;
    private @Nullable MachineInstance spare;
    private final long initialMemorySize;

    private long randomState;

    private long softFuelLimit;
    private long hardFuelLimit;
    private long lastCallFuel;

    private final @NotNull ScriptSnapshot recoveryPoint;
    private boolean recoveryPointMarked;

    private int depth;
    private int hostCallDepth;
    private long uncatchableError;
    private boolean softLimitReached;
    private boolean trapped;
    private @Nullable Throwable hostFailure;
    private boolean usable;
    private boolean closed;

    ScriptMachine(@NotNull ScriptRuntime runtime, @NotNull ScriptMachineSettings settings) {
        this.runtime  = runtime;
        this.settings = settings;

        this.executor = Executors.newSingleThreadExecutor(this::createThread);
        this.thread   = null;

        this.functions     = new ArrayList<>();
        this.functionNames = new ArrayList<>();
        this.handlePools   = new ArrayList<>();

        this.randomState = settings.getSeed();

        this.softFuelLimit = UNLIMITED_FUEL;
        this.hardFuelLimit = UNLIMITED_FUEL;
        this.lastCallFuel  = 0;

        this.recoveryPoint       = new ScriptSnapshot();
        this.recoveryPointMarked = false;

        this.depth            = 0;
        this.hostCallDepth    = 0;
        this.uncatchableError = ScriptValueUtils.UNDEFINED;
        this.softLimitReached = false;
        this.trapped          = false;
        this.hostFailure      = null;
        this.usable           = true;
        this.closed           = false;

        try {
            this.execute(() -> {
                NativeStackUtils.commitCurrentThreadStack();

                return null;
            });

            this.current = this.execute(this::createInitializedInstance);

            MachineInstance fresh = this.execute(() -> new MachineInstance(runtime.getModule()));

            this.spare             = fresh;
            this.initialMemorySize = this.execute(() -> fresh.memory.getSize());
        } catch (RuntimeException | Error failure) {
            this.executor.shutdown();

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
     * @return the soft fuel limit of a call, or {@link #UNLIMITED_FUEL}
     */
    public long getSoftFuelLimit() {
        return this.softFuelLimit;
    }

    /**
     * @return the hard fuel limit of a call, or {@link #UNLIMITED_FUEL}
     */
    public long getHardFuelLimit() {
        return this.hardFuelLimit;
    }

    /**
     * Sets the fuel limits of the calls from now on. QuickJS checks the soft limit every 10,000 polls of the running code (loop jumps and
     * calls) and C code without polls runs on, so a call overshoots it by up to some tens of millions; the hard limit sits that far above it.
     *
     * @param softFuelLimit the fuel after which a call is ended cleanly, or {@link #UNLIMITED_FUEL}
     * @param hardFuelLimit the fuel after which a call traps, at least the soft limit, or {@link #UNLIMITED_FUEL}
     * @throws IllegalArgumentException if a limit is not positive or the hard limit is below the soft limit
     * @throws IllegalStateException    if the machine is closed or runs a call
     */
    public void setFuelLimits(long softFuelLimit, long hardFuelLimit) {
        if (softFuelLimit < 1 || hardFuelLimit < softFuelLimit) {
            throw Exceptions.newIllegalArgumentException("The fuel limits {0} and {1} are not positive and ascending", softFuelLimit, hardFuelLimit);
        }

        this.execute(() -> {
            this.checkNoCall();

            this.softFuelLimit = softFuelLimit;
            this.hardFuelLimit = hardFuelLimit;

            return null;
        });
    }

    /**
     * @return the fuel that the last call from outside used, its nested calls included
     */
    public long getLastCallFuel() {
        return this.lastCallFuel;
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
     * Evaluates global code. The completion value becomes an {@link Integer} or {@link Double} for a number, a {@link Boolean}, a
     * {@link String} for a string, {@code null} for {@code undefined} and {@code null}, and the text of any other value.
     *
     * @param fileName the file name of the code in error stacks
     * @param source   the code
     * @return the completion value
     * @throws ScriptException       if the code throws, does not compile or runs out of memory or budget
     * @throws IllegalStateException if the machine is closed or waits for a restored snapshot
     */
    public @Nullable Object evaluate(@NotNull String fileName, @NotNull String source) throws ScriptException {
        return this.runCall(() -> {
            MachineInstance target = this.current;
            byte[] sourceBytes = source.getBytes(StandardCharsets.UTF_8);
            long sourceAddress = this.writeText(sourceBytes);
            long fileNameAddress = this.writeText(fileName.getBytes(StandardCharsets.UTF_8));

            long result = target.evaluate.call(sourceAddress, sourceBytes.length, fileNameAddress, EVAL_TYPE_GLOBAL, this.getJobMode());

            target.free.call(sourceAddress);
            target.free.call(fileNameAddress);

            return this.takeResult(result);
        });
    }

    /**
     * Calls a global function.
     *
     * @param functionName the global name of the function
     * @param arguments    the arguments, as the results of a {@link ScriptFunction} become script values
     * @return the result, as {@link #evaluate} returns the completion value
     * @throws ScriptException          if the function throws, is no function or runs out of memory or budget
     * @throws IllegalArgumentException if an argument has a type that scripts cannot take
     * @throws IllegalStateException    if the machine is closed or waits for a restored snapshot
     */
    public @Nullable Object call(@NotNull String functionName, @Nullable Object @NotNull ... arguments) throws ScriptException {
        for (Object argument : arguments) {
            checkHostValue(argument);
        }

        return this.runCall(() -> {
            MachineInstance target = this.current;
            long global = target.getGlobalObject.call();
            long function = this.getPropertyValue(global, functionName);

            target.freeValue.call(global);

            if (ScriptValueUtils.getTag(function) == ScriptValueUtils.TAG_EXCEPTION) {
                throw this.takeScriptException();
            }

            long argumentAddress = arguments.length > 0 ? this.allocate((long) arguments.length * Long.BYTES) : NO_ADDRESS;
            long[] values = new long[arguments.length];

            for (int index = 0; index < arguments.length; index++) {
                values[index] = this.toScriptValue(arguments[index]);

                target.memory.getData().set(MEMORY_LONG, argumentAddress + (long) index * Long.BYTES, values[index]);
            }

            long result = target.call.call(function, ScriptValueUtils.UNDEFINED, arguments.length, argumentAddress, this.getJobMode());

            for (long value : values) {
                target.freeValue.call(value);
            }

            if (argumentAddress != NO_ADDRESS) {
                target.free.call(argumentAddress);
            }

            target.freeValue.call(function);

            return this.takeResult(result);
        });
    }

    /**
     * Marks the recovery point: the state that the machine returns to when a later call traps. With
     * {@link ScriptMachineSettings#isRecoveryPointPerCall()} the machine marks one before every call from outside by itself; a restored
     * snapshot, a defined host function and a created handle pool remove the mark.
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
     * Captures the state of the machine into a new snapshot.
     *
     * @return the created {@link ScriptSnapshot} instance
     * @throws IllegalStateException if the machine is closed, runs a call or waits for a restored snapshot
     */
    public @NotNull ScriptSnapshot captureSnapshot() {
        ScriptSnapshot snapshot = new ScriptSnapshot();

        this.captureSnapshot(snapshot);

        return snapshot;
    }

    /**
     * Captures the state of the machine into a snapshot, replacing what it held and reusing its buffers.
     *
     * @param snapshot the snapshot
     * @throws IllegalStateException if the machine is closed, runs a call or waits for a restored snapshot
     */
    public void captureSnapshot(@NotNull ScriptSnapshot snapshot) {
        this.execute(() -> {
            this.checkIdle();
            this.captureState(snapshot);

            return null;
        });
    }

    /**
     * Restores a snapshot of this machine or of another machine with the same settings, host functions and handle pools. Afterwards the
     * machine takes calls again and has no recovery point.
     *
     * @param snapshot the snapshot
     * @throws IllegalArgumentException if the snapshot is empty or its host functions or handle pools do not fit the machine
     * @throws IllegalStateException    if the machine is closed or runs a call
     */
    public void restoreSnapshot(@NotNull ScriptSnapshot snapshot) {
        this.execute(() -> {
            this.checkNoCall();

            if (!snapshot.isCaptured()) {
                throw Exceptions.newIllegalArgumentException("The snapshot is empty");
            }

            if (snapshot.functionCount != this.functions.size() || snapshot.handleStates.size() != this.handlePools.size()) {
                throw Exceptions.newIllegalArgumentException("The snapshot holds {0} host functions and {1} handle pools, the machine {2} and {3}",
                                                             snapshot.functionCount, snapshot.handleStates.size(), this.functions.size(),
                                                             this.handlePools.size());
            }

            this.restoreMemory(snapshot.memory, snapshot.memorySize, snapshot.stackPointer);

            this.randomState = snapshot.randomState;

            for (int index = 0; index < this.handlePools.size(); index++) {
                this.handlePools.get(index).restoreState(snapshot.handleStates.get(index));
            }

            this.usable              = true;
            this.recoveryPointMarked = false;

            return null;
        });
    }

    /**
     * Writes the state of the machine: the linear memory, the stack pointer, the state of its own random generator, the number of its host
     * functions and the slots of its handle pools, the objects through the codecs of the pools.
     *
     * @param writer the writer of the snapshot
     * @throws IllegalStateException if the machine is closed, runs a call or waits for a restored snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        this.execute(() -> {
            this.checkIdle();

            writer.writeBytes(this.current.memory.getData().toArray(ValueLayout.JAVA_BYTE));
            writer.writeInt((int) this.current.stackPointer.getValue());
            writer.writeLong(this.randomState);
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
     * @throws IOException           if the snapshot ends early, its memory is invalid, or its host functions or handle pools do not fit the machine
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
     * @param hash the hash being computed
     * @throws IllegalStateException if the machine is closed or runs a call
     */
    @Override
    public void contributeStateHash(@NotNull StateHash hash) {
        this.execute(() -> {
            this.checkNoCall();

            MemorySegment data = this.current.memory.getData();
            long size = data.byteSize();

            hash.mixLong(size);

            for (long offset = this.current.stackHigh; offset < size; offset += Long.BYTES) {
                hash.mixLong(data.get(MEMORY_LONG, offset));
            }

            hash.mix((int) this.current.stackPointer.getValue());
            hash.mixLong(this.randomState);
            hash.mix(this.functions.size());

            for (ScriptHandles<?> handles : this.handlePools) {
                handles.contributeStateHash(hash);
            }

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

    private @NotNull Thread createThread(@NotNull Runnable runnable) {
        Thread created = new Thread(null, runnable, THREAD_NAME_PREFIX + THREAD_NUMBERS.incrementAndGet(), THREAD_STACK_SIZE);

        created.setDaemon(true);

        this.thread = created;

        return created;
    }

    /**
     * Runs a task on the machine's thread and waits for it; a task of the machine's own thread runs at once.
     */
    @SuppressWarnings("unchecked")
    private <T, E extends Exception> T execute(@NotNull MachineTask<T, E> task) throws E {
        if (this.closed) {
            throw Exceptions.newIllegalStateException("The script machine is closed");
        }

        if (Thread.currentThread() == this.thread) {
            return task.run();
        }

        Callable<T> callable = task::run;
        Future<T> future = this.executor.submit(callable);
        boolean interrupted = false;

        try {
            while (true) {
                try {
                    return future.get();
                } catch (InterruptedException exception) {
                    interrupted = true;
                }
            }
        } catch (ExecutionException exception) {
            Throwable cause = exception.getCause();

            if (cause instanceof RuntimeException runtimeException) {
                throw runtimeException;
            }

            if (cause instanceof Error error) {
                throw error;
            }

            throw (E) cause;
        } finally {
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private @NotNull MachineInstance createInitializedInstance() {
        MachineInstance instance = new MachineInstance(this.runtime.getModule());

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

        this.current.instance.setFuel(this.hardFuelLimit);

        this.softLimitReached = false;
        this.trapped          = false;
        this.hostFailure      = null;
        this.depth            = 1;

        T result = null;
        ScriptException failure = null;
        WasmtimeException trap = null;

        try {
            result = body.run();
        } catch (ScriptException exception) {
            failure = exception;
        } catch (WasmtimeException exception) {
            trap = exception;
        } finally {
            this.depth            = 0;
            this.hostCallDepth    = 0;
            this.uncatchableError = ScriptValueUtils.UNDEFINED;
        }

        this.lastCallFuel = this.hardFuelLimit - this.current.instance.getFuel();

        if (trap != null || this.trapped) {
            throw this.recoverFromTrap(trap);
        }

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
            this.restoreMemory(this.recoveryPoint.memory, this.recoveryPoint.memorySize, this.recoveryPoint.stackPointer);

            this.randomState = this.recoveryPoint.randomState;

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
        byte[] memory = reader.readByteArray();
        int stackPointer = reader.readInt();
        long randomState = reader.readLong();
        int functionCount = reader.readInt();
        int poolCount = reader.readInt();

        if (memory.length < this.initialMemorySize || memory.length % WasmtimeMemory.PAGE_SIZE != 0) {
            throw Exceptions.newIOException("The state snapshot holds a script memory of {0} bytes, not whole pages of at least {1} bytes.",
                                            memory.length, this.initialMemorySize);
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
            this.restoreMemory(memory, memory.length, stackPointer);
        } catch (WasmtimeException exception) {
            throw Exceptions.newIOException(exception, "The state snapshot holds a script memory of {0} bytes, more than a machine holds.",
                                            memory.length);
        }

        this.randomState         = randomState;
        this.usable              = true;
        this.recoveryPointMarked = false;
    }

    private void captureState(@NotNull ScriptSnapshot snapshot) {
        MemorySegment data = this.current.memory.getData();
        int size = (int) data.byteSize();

        if (snapshot.memory.length < size) {
            snapshot.memory = new byte[size];
        }

        MemorySegment.copy(data, ValueLayout.JAVA_BYTE, 0, snapshot.memory, 0, size);

        snapshot.memorySize   = size;
        snapshot.stackPointer = (int) this.current.stackPointer.getValue();

        snapshot.randomState = this.randomState;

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
     * Restores the linear memory and the stack pointer: in place when the memory is not larger than the restored one, else in the spare store,
     * which becomes the current one while a new spare store is made. A failed restore keeps the spare store.
     */
    private void restoreMemory(byte @NotNull [] memory, int size, int stackPointer) {
        MachineInstance target = this.current;

        if (target.memory.getSize() > size) {
            MachineInstance unused = this.spare;

            target     = unused != null ? unused : new MachineInstance(this.runtime.getModule());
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

        MemorySegment.copy(memory, 0, target.memory.getData(), ValueLayout.JAVA_BYTE, 0, size);
        target.stackPointer.setValue(stackPointer);

        if (target != this.current) {
            this.current.close();

            this.current = target;
            this.spare   = new MachineInstance(this.runtime.getModule());
        }
    }

    private @Nullable WasmtimeHostFunction resolveImport(@NotNull WasmtimeImport hostImport) {
        return switch (hostImport.getModuleName() + '.' + hostImport.getName()) {
            case "sc4j.call_function" -> this::callHostFunction;
            case "sc4j.interrupt" -> slots -> slots.set(ValueLayout.JAVA_INT, 0, this.pollInterrupt());
            case "sc4j.date_now" -> this.guardHostFunction(slots -> slots.set(ValueLayout.JAVA_LONG, 0, this.settings.getClock().getTimeMillis()));
            case "sc4j.next_random" -> this.guardHostFunction(slots -> slots.set(ValueLayout.JAVA_LONG, 0, this.nextRandomBits()));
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
     * the calling script too, whatever the function returns or throws.
     */
    private void callHostFunction(@NotNull MemorySegment slots) {
        int functionIndex = slots.get(ValueLayout.JAVA_INT, 0);
        int argumentCount = slots.get(ValueLayout.JAVA_INT, 2 * WasmtimeLibrary.SLOT_SIZE);
        long argumentAddress = toAddress(slots.get(ValueLayout.JAVA_INT, 3 * WasmtimeLibrary.SLOT_SIZE));

        ScriptCall call = new ScriptCall(this, this.functionNames.get(functionIndex), argumentAddress, argumentCount);

        long result;

        this.hostCallDepth++;

        try {
            result = this.toScriptValue(this.functions.get(functionIndex).call(call));
        } catch (ScriptTrapException exception) {
            this.recordHostFailure(exception);

            throw Exceptions.newIllegalStateException(exception, "A nested call of {0} trapped", call.getFunctionName());
        } catch (ScriptException exception) {
            result = this.hasUncatchableError() ? ScriptValueUtils.UNDEFINED : this.throwScriptError(String.valueOf(exception.getMessage()));
        } catch (RuntimeException | Error failure) {
            this.recordHostFailure(failure);

            throw failure;
        } finally {
            this.hostCallDepth--;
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

    private int pollInterrupt() {
        if (this.softFuelLimit == UNLIMITED_FUEL || this.hardFuelLimit - this.current.instance.getFuel() < this.softFuelLimit) {
            return 0;
        }

        this.softLimitReached = true;

        return 1;
    }

    private long nextRandomBits() {
        ScriptRandom random = this.settings.getRandom();

        if (random != null) {
            return random.nextBits();
        }

        this.randomState += SPLIT_MIX_INCREMENT;

        long mixed = this.randomState;

        mixed = (mixed ^ mixed >>> SPLIT_MIX_FIRST_SHIFT) * SPLIT_MIX_FIRST_MULTIPLIER;
        mixed = (mixed ^ mixed >>> SPLIT_MIX_SECOND_SHIFT) * SPLIT_MIX_SECOND_MULTIPLIER;

        return mixed ^ mixed >>> SPLIT_MIX_THIRD_SHIFT;
    }

    /**
     * Converts a host value to an owned script value.
     */
    private long toScriptValue(@Nullable Object value) throws ScriptException {
        return switch (value) {
            case null -> ScriptValueUtils.UNDEFINED;
            case Integer number -> ScriptValueUtils.newInt(number);
            case Short number -> ScriptValueUtils.newInt(number);
            case Byte number -> ScriptValueUtils.newInt(number);
            case Long number -> number == number.intValue() ? ScriptValueUtils.newInt(number.intValue()) : ScriptValueUtils.newDouble(number);
            case Double number -> ScriptValueUtils.newDouble(number);
            case Float number -> ScriptValueUtils.newDouble(number);
            case Boolean flag -> ScriptValueUtils.newBoolean(flag);
            case String text -> this.newStringValue(text);
            default -> throw Exceptions.newIllegalArgumentException("Scripts cannot take a value of {0}", value.getClass().getName());
        };
    }

    /**
     * Converts an owned result to a host value and frees it; an exception result becomes the thrown {@link ScriptException}.
     */
    private @Nullable Object takeResult(long result) throws ScriptException {
        if (ScriptValueUtils.getTag(result) == ScriptValueUtils.TAG_EXCEPTION) {
            throw this.takeScriptException();
        }

        try {
            int tag = ScriptValueUtils.getTag(result);

            if (tag == ScriptValueUtils.TAG_INT) {
                return (int) result;
            }

            if (ScriptValueUtils.isFloat64(result)) {
                return ScriptValueUtils.getDouble(result);
            }

            if (tag == ScriptValueUtils.TAG_BOOL) {
                return (int) result != 0;
            }

            if (tag == ScriptValueUtils.TAG_NULL || tag == ScriptValueUtils.TAG_UNDEFINED || tag == ScriptValueUtils.TAG_UNINITIALIZED) {
                return null;
            }

            return this.readString(result);
        } finally {
            this.current.freeValue.call(result);
        }
    }

    /**
     * Takes the pending exception of the context and turns it into the {@link ScriptException} of the call.
     */
    private @NotNull ScriptException takeScriptException() {
        MachineInstance target = this.current;
        long exception = target.takeException.call();
        boolean uncatchable = this.hostCallDepth > 0 && target.isUncatchable.call(exception) != 0;

        if (this.softLimitReached) {
            this.releaseException(exception, uncatchable);

            return new ScriptBudgetException("The call used up its soft fuel limit");
        }

        String message = this.convertToString(exception);
        String stack = null;

        if (message == null) {
            this.discardException();

            message = UNKNOWN_EXCEPTION;
        }

        if (ScriptValueUtils.getTag(exception) == ScriptValueUtils.TAG_OBJECT) {
            long stackValue = this.getPropertyValue(exception, STACK_PROPERTY);

            if (ScriptValueUtils.isString(stackValue)) {
                stack = this.convertToString(stackValue);
            }

            if (ScriptValueUtils.getTag(stackValue) == ScriptValueUtils.TAG_EXCEPTION || stack == null && ScriptValueUtils.isString(stackValue)) {
                this.discardException();
            }

            target.freeValue.call(stackValue);
        }

        this.releaseException(exception, uncatchable);

        return new ScriptException(message, stack, null);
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
     * Throws an {@code Error} with a message in the running script and returns the exception value for a host function to return.
     */
    private long throwScriptError(@NotNull String message) {
        MachineInstance target = this.current;
        byte[] bytes = message.getBytes(StandardCharsets.UTF_8);
        long address = this.writeText(bytes);
        long exception = target.throwError.call(address, bytes.length);

        target.free.call(address);

        return exception;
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

    private long getPropertyValue(long object, @NotNull String name) {
        MachineInstance target = this.current;
        byte[] bytes = name.getBytes(StandardCharsets.UTF_8);
        long address = this.writeText(bytes);
        long value = target.getProperty.call(object, address, bytes.length);

        target.free.call(address);

        return value;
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

        if (Thread.currentThread() == this.thread) {
            throw Exceptions.newIllegalStateException("A host function cannot close its own machine");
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

            this.executor.shutdown();
            this.runtime.releaseMachine();
        }
    }
}
