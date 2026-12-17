package org.fogofwarlabs.sc4j.engine.script;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.script.wasmtime.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;

import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.nio.charset.StandardCharsets;
import java.util.function.LongSupplier;

/**
 * Runs the QuickJS build in one instance with fixed host functions: the clock at {@link #DATE_NOW}, the random bits of a given supplier, an
 * interrupt after a given number of polls, no script host functions, and the WASI imports answering {@code EBADF} for files and
 * {@code ENOSYS} for the clock.
 */
final class QuickJsWasmScenario implements AutoCloseable {
    /**
     * The time of the host clock in milliseconds since 1970 (2026-01-01T00:00:00Z).
     */
    static final long DATE_NOW = 1_767_225_600_000L;

    /**
     * The fuel of every machine; a script that runs out of it fails the test.
     */
    static final long FUEL = 2_000_000_000L;

    private static final int WASI_ERRNO_BADF = 8;
    private static final int WASI_ERRNO_NOSYS = 52;

    private static final int TAG_EXCEPTION = 6;
    private static final int EVAL_TYPE_GLOBAL = 0;
    private static final int RUN_JOBS = 1;
    private static final long NO_INTERRUPT = -1;

    private static final @NotNull String FILE_NAME = "<test>";

    /**
     * Returns the QuickJS tag of a value.
     *
     * @param value the value, a NaN-boxed JSValue
     * @return the tag
     */
    static int tagOf(long value) {
        return (int) (value >>> 32);
    }

    private static long addressOf(long pointer) {
        return pointer & 0xFFFF_FFFFL;
    }


    private final @NotNull LongSupplier random;

    private long interruptAfter;
    private long interruptPolls;

    private final @NotNull WasmtimeInstance instance;
    private final @NotNull WasmtimeMemory memory;

    private final @NotNull WasmtimeFunction allocate;
    private final @NotNull WasmtimeFunction free;
    private final @NotNull WasmtimeFunction freeValue;
    private final @NotNull WasmtimeFunction evaluate;
    private final @NotNull WasmtimeFunction convertToString;
    private final @NotNull WasmtimeFunction freeString;
    private final @NotNull WasmtimeFunction takeException;

    /**
     * Creates a {@link QuickJsWasmScenario} instance and initializes its runtime.
     *
     * @param module      the compiled QuickJS build
     * @param seed        the seed of the context
     * @param memoryLimit the memory limit of the runtime in bytes, or {@code 0} for none
     * @param random      gives the random bits of {@code Math.random}
     */
    QuickJsWasmScenario(@NotNull WasmtimeModule module, long seed, long memoryLimit, @NotNull LongSupplier random) {
        this.random = random;

        this.interruptAfter = NO_INTERRUPT;
        this.interruptPolls = 0;

        this.instance = new WasmtimeInstance(module, this::resolve, FUEL);
        this.memory   = this.instance.getMemory("memory");

        this.allocate        = this.instance.getFunction("sc4j_malloc");
        this.free            = this.instance.getFunction("sc4j_free");
        this.freeValue       = this.instance.getFunction("sc4j_free_value");
        this.evaluate        = this.instance.getFunction("sc4j_eval");
        this.convertToString = this.instance.getFunction("sc4j_to_string");
        this.freeString      = this.instance.getFunction("sc4j_free_string");
        this.takeException   = this.instance.getFunction("sc4j_take_exception");

        this.instance.getFunction("_initialize").call();

        long result = this.instance.getFunction("sc4j_init").call(seed, memoryLimit);

        Assertions.assertEquals(0, result, "sc4j_init failed");
    }

    /**
     * @return the instance of this machine
     */
    @NotNull WasmtimeInstance getInstance() {
        return this.instance;
    }


    /**
     * Makes the interrupt hook ask to end the running script from the given poll on.
     *
     * @param polls the number of polls answered with "go on" first
     */
    void interruptAfter(long polls) {
        this.interruptAfter = polls;
        this.interruptPolls = 0;
    }

    /**
     * Runs a script that must not throw.
     *
     * @param source the script
     * @return the completion value as text
     */
    @NotNull String evaluate(@NotNull String source) {
        long value = this.run(source);

        if (tagOf(value) == TAG_EXCEPTION) {
            Assertions.fail("The script threw " + this.readException());
        }

        return this.readValue(value);
    }

    /**
     * Runs a script that must throw.
     *
     * @param source the script
     * @return the thrown value as text
     */
    @NotNull String evaluateThrown(@NotNull String source) {
        long value = this.run(source);

        if (tagOf(value) != TAG_EXCEPTION) {
            Assertions.fail("The script did not throw but gave " + this.readValue(value));
        }

        return this.readException();
    }

    /**
     * @return a copy of the whole linear memory
     */
    byte @NotNull [] copyMemory() {
        return this.memory.getData().toArray(ValueLayout.JAVA_BYTE);
    }

    private long run(@NotNull String source) {
        byte[] bytes = source.getBytes(StandardCharsets.UTF_8);

        long sourcePointer = this.writeText(bytes);
        long fileNamePointer = this.writeText(FILE_NAME.getBytes(StandardCharsets.UTF_8));

        try {
            return this.evaluate.call(sourcePointer, bytes.length, fileNamePointer, EVAL_TYPE_GLOBAL, RUN_JOBS);
        } finally {
            this.free.call(sourcePointer);
            this.free.call(fileNamePointer);
        }
    }

    private @NotNull String readException() {
        return this.readValue(this.takeException.call());
    }

    private @NotNull String readValue(long value) {
        long lengthPointer = addressOf(this.allocate.call(Integer.BYTES));

        try {
            long text = addressOf(this.convertToString.call(value, lengthPointer));

            if (text == 0) {
                return "<no text>";
            }

            MemorySegment data = this.memory.getData();
            int length = data.get(ValueLayout.JAVA_INT, lengthPointer);
            String result = new String(data.asSlice(text, length).toArray(ValueLayout.JAVA_BYTE), StandardCharsets.UTF_8);

            this.freeString.call(text);

            return result;
        } finally {
            this.freeValue.call(value);
            this.free.call(lengthPointer);
        }
    }

    private long writeText(byte @NotNull [] bytes) {
        long pointer = addressOf(this.allocate.call(bytes.length + 1L));

        if (pointer == 0) {
            throw Exceptions.newIllegalStateException("sc4j_malloc failed for {0} bytes", bytes.length + 1);
        }

        MemorySegment data = this.memory.getData();

        MemorySegment.copy(bytes, 0, data, ValueLayout.JAVA_BYTE, pointer, bytes.length);
        data.set(ValueLayout.JAVA_BYTE, pointer + bytes.length, (byte) 0);

        return pointer;
    }

    private int pollInterrupt() {
        if (this.interruptAfter == NO_INTERRUPT) {
            return 0;
        }

        this.interruptPolls++;

        return this.interruptPolls > this.interruptAfter ? 1 : 0;
    }

    private @Nullable WasmtimeHostFunction resolve(@NotNull WasmtimeImport hostImport) {
        return switch (hostImport.getModuleName() + '.' + hostImport.getName()) {
            case "sc4j.interrupt" -> slots -> slots.set(ValueLayout.JAVA_INT, 0, this.pollInterrupt());
            case "sc4j.date_now" -> slots -> slots.set(ValueLayout.JAVA_LONG, 0, DATE_NOW);
            case "sc4j.next_random" -> slots -> slots.set(ValueLayout.JAVA_LONG, 0, this.random.getAsLong());
            case "sc4j.call_function" -> slots -> {
                throw Exceptions.newUnsupportedOperationException("The test machine has no script host functions");
            };
            case "wasi_snapshot_preview1.clock_time_get" -> slots -> slots.set(ValueLayout.JAVA_INT, 0, WASI_ERRNO_NOSYS);
            case "wasi_snapshot_preview1.fd_close", "wasi_snapshot_preview1.fd_fdstat_get", "wasi_snapshot_preview1.fd_seek",
                 "wasi_snapshot_preview1.fd_write" -> slots -> slots.set(ValueLayout.JAVA_INT, 0, WASI_ERRNO_BADF);
            default -> null;
        };
    }


    @Override
    public void close() {
        this.instance.close();
    }
}
