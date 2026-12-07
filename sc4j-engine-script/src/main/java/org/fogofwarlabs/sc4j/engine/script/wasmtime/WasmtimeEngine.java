package org.fogofwarlabs.sc4j.engine.script.wasmtime;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.util.List;

/**
 * Holds a wasmtime engine with the deterministic configuration of the script host: fuel on, no epoch interruption, no Cranelift NaN
 * canonicalization, a fixed native stack limit of the Wasm code, and every Wasm feature off that the script build does not use.
 * <p>
 * The native stack limit ({@link #MAX_WASM_STACK_SIZE}) is large enough that every deep recursion of the script code meets the JavaScript
 * stack check of the QuickJS build (a {@code RangeError}) before the native limit, whose trap depth differs between platforms and libraries.
 * The runtime-only library caps the native stack at its asynchronous stack size of 2 MiB, which it cannot change, so only the full library
 * runs the script host.
 */
@ApiStatus.Internal
public final class WasmtimeEngine implements AutoCloseable {
    /**
     * The native stack in bytes that Wasm code may use below its first entry on a thread, host frames of nested calls included. A thread that
     * calls into an instance needs this much free stack beyond its own frames, or a deep recursion crashes the process instead of trapping.
     * It is at least twice the native stack that the deepest call recursion of the QuickJS build takes up to its stack check, calls through
     * built-in functions and host functions included. The parsers and serializers, which take up to 15 times more native stack than C stack per
     * level, reach their stack check within it with a smaller margin.
     */
    public static final long MAX_WASM_STACK_SIZE = 288L * 1024 * 1024;

    private static final @NotNull List<@NotNull String> REQUIRED_DISABLED_FLAGS = List.of("epoch_interruption", "wasm_simd", "wasm_relaxed_simd");
    private static final @NotNull List<@NotNull String> OPTIONAL_DISABLED_FLAGS = List.of("cranelift_nan_canonicalization", "wasm_threads",
                                                                                          "wasm_exceptions", "wasm_gc", "wasm_function_references",
                                                                                          "wasm_stack_switching", "wasm_component_model", "gc_support",
                                                                                          "concurrency_support");

    private static final @NotNull String MAX_WASM_STACK_PROPERTY = "max_wasm_stack";
    private static final @NotNull String ASYNC_STACK_SIZE_PROPERTY = "async_stack_size";
    private static final @NotNull String TARGET_PROPERTY = "target";

    private static void setFlag(@NotNull WasmtimeLibrary library, @NotNull MemorySegment config, @NotNull String property, boolean value,
                                boolean required) throws Throwable {
        MethodHandle setter = library.findConfigFlag(property);

        if (setter == null) {
            if (required) {
                throw Exceptions.newIllegalArgumentException("The wasmtime library lacks the configuration property {0}", property);
            }

            return;
        }

        setter.invokeExact(config, value);
    }

    private static void setTarget(@NotNull WasmtimeLibrary library, @NotNull MemorySegment config, @NotNull String target) throws Throwable {
        MethodHandle setter = requireConfigProperty(library, TARGET_PROPERTY, FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS,
                                                                                                    ValueLayout.ADDRESS));

        try (Arena arena = Arena.ofConfined()) {
            library.checkError((MemorySegment) setter.invokeExact(config, arena.allocateFrom(target)));
        }
    }

    private static @NotNull MethodHandle requireConfigProperty(@NotNull WasmtimeLibrary library, @NotNull String property,
                                                               @NotNull FunctionDescriptor descriptor) {
        MethodHandle setter = library.findConfigProperty(property, descriptor);

        if (setter == null) {
            throw Exceptions.newIllegalArgumentException("The wasmtime library lacks the configuration property {0}", property);
        }

        return setter;
    }


    private final @NotNull WasmtimeLibrary library;
    private final @NotNull MemorySegment handle;

    private boolean closed;

    /**
     * Creates a {@link WasmtimeEngine} instance that compiles for this machine with the CPU features it detects.
     *
     * @param library the wasmtime library
     * @throws IllegalArgumentException if the library lacks a required configuration property
     */
    public WasmtimeEngine(@NotNull WasmtimeLibrary library) {
        this(library, null);
    }

    /**
     * Creates a {@link WasmtimeEngine} instance.
     *
     * @param library the wasmtime library
     * @param target  the target triple to compile for with its baseline CPU features (such as {@code x86_64-pc-windows-msvc}), or {@code null} for this machine
     * @throws IllegalArgumentException if the library lacks a required configuration property, such as the runtime-only library
     * @throws WasmtimeException        if the library does not know the target
     */
    public WasmtimeEngine(@NotNull WasmtimeLibrary library, @Nullable String target) {
        this.library = library;

        FunctionDescriptor sizeSetter = FunctionDescriptor.ofVoid(ValueLayout.ADDRESS, ValueLayout.JAVA_LONG);
        MethodHandle asyncStackSize = requireConfigProperty(library, ASYNC_STACK_SIZE_PROPERTY, sizeSetter);
        MethodHandle maxWasmStack = requireConfigProperty(library, MAX_WASM_STACK_PROPERTY, sizeSetter);

        try {
            MemorySegment config = (MemorySegment) library.configNew.invokeExact();

            setFlag(library, config, "consume_fuel", true, true);
            setFlag(library, config, "wasm_relaxed_simd_deterministic", true, false);

            for (String property : REQUIRED_DISABLED_FLAGS) {
                setFlag(library, config, property, false, true);
            }

            for (String property : OPTIONAL_DISABLED_FLAGS) {
                setFlag(library, config, property, false, false);
            }

            asyncStackSize.invokeExact(config, MAX_WASM_STACK_SIZE);
            maxWasmStack.invokeExact(config, MAX_WASM_STACK_SIZE);

            if (target != null) {
                setTarget(library, config, target);
            }

            this.handle = (MemorySegment) library.engineNewWithConfig.invokeExact(config);
        } catch (Throwable throwable) {
            throw WasmtimeLibrary.propagate(throwable);
        }

        this.closed = false;
    }

    /**
     * @return the wasmtime library of this engine
     */
    public @NotNull WasmtimeLibrary getLibrary() {
        return this.library;
    }

    /**
     * @return the {@code wasm_engine_t} of this engine
     * @throws IllegalStateException if the engine is closed
     */
    @NotNull MemorySegment getHandle() {
        if (this.closed) {
            throw Exceptions.newIllegalStateException("The wasmtime engine is closed");
        }

        return this.handle;
    }


    /**
     * Compiles a Wasm module, which needs the full library.
     *
     * @param wasm the bytes of the module
     * @return the created {@link WasmtimeModule} instance
     * @throws UnsupportedOperationException if the library is the runtime-only one
     * @throws IllegalArgumentException      if the module imports something other than functions
     * @throws WasmtimeException             if the module does not validate
     */
    public @NotNull WasmtimeModule compileModule(byte @NotNull [] wasm) {
        MethodHandle moduleNew = this.library.moduleNew;

        if (moduleNew == null) {
            throw Exceptions.newUnsupportedOperationException("The runtime-only wasmtime library does not compile modules");
        }

        return this.createModule(moduleNew, wasm);
    }

    /**
     * Loads a module that {@link WasmtimeModule#serialize()} wrote. The artifact must come from the same wasmtime version and engine
     * configuration and from a target this machine runs; it is trusted as it is, so it must come from the engine's own build, never from the
     * network or a map.
     *
     * @param artifact the bytes of the precompiled module
     * @return the created {@link WasmtimeModule} instance
     * @throws IllegalArgumentException if the module imports something other than functions
     * @throws WasmtimeException        if the artifact comes from another wasmtime version, configuration or target
     */
    public @NotNull WasmtimeModule loadModule(byte @NotNull [] artifact) {
        return this.createModule(this.library.moduleDeserialize, artifact);
    }

    private @NotNull WasmtimeModule createModule(@NotNull MethodHandle creator, byte @NotNull [] bytes) {
        MemorySegment module;

        try (Arena arena = Arena.ofConfined()) {
            MemorySegment input = arena.allocate(Math.max(1, bytes.length));
            MemorySegment output = arena.allocate(ValueLayout.ADDRESS);

            MemorySegment.copy(bytes, 0, input, ValueLayout.JAVA_BYTE, 0, bytes.length);
            this.library.checkError((MemorySegment) creator.invokeExact(this.getHandle(), input, (long) bytes.length, output));

            module = output.get(ValueLayout.ADDRESS, 0);
        } catch (Throwable throwable) {
            throw WasmtimeLibrary.propagate(throwable);
        }

        return new WasmtimeModule(this, module);
    }

    /**
     * Deletes the engine. Its modules and instances must be closed first.
     */
    @Override
    public void close() {
        if (this.closed) {
            return;
        }

        this.closed = true;

        try {
            this.library.engineDelete.invokeExact(this.handle);
        } catch (Throwable throwable) {
            throw WasmtimeLibrary.propagate(throwable);
        }
    }
}
