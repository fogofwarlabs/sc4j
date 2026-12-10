package org.fogofwarlabs.sc4j.engine.script.wasmtime;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.lang.foreign.*;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Loads a wasmtime C API library (the full library, which also compiles modules, or the runtime-only one) and binds the functions the script
 * host calls: the short accessors as critical downcalls, the functions that compile, create, delete or run code as plain ones. The struct
 * layouts are those of 64-bit targets.
 */
@ApiStatus.Internal
public final class WasmtimeLibrary {
    /**
     * The size of {@code wasmtime_val_raw_t}, one argument or result slot of an unchecked call.
     */
    public static final long SLOT_SIZE = 16;

    static final long FUNCTION_SIZE = 16;
    static final long EXTERN_SIZE = 32;
    static final long EXTERN_ITEM_OFFSET = 8;
    static final long VALUE_SIZE = 32;
    static final long VALUE_ITEM_OFFSET = 8;
    static final long INSTANCE_SIZE = 16;
    static final long VECTOR_SIZE = 16;
    static final long VECTOR_DATA_OFFSET = 8;

    static final byte EXTERN_FUNCTION = 0;
    static final byte EXTERN_GLOBAL = 1;
    static final byte EXTERN_MEMORY = 3;

    private static final @NotNull String CONFIG_PREFIX = "wasmtime_config_";
    private static final @NotNull String CONFIG_SUFFIX = "_set";

    private static final @NotNull Linker LINKER = Linker.nativeLinker();
    private static final @NotNull FunctionDescriptor HOST_FUNCTION_DESCRIPTOR = FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS,
                                                                                                      ValueLayout.ADDRESS, ValueLayout.ADDRESS,
                                                                                                      ValueLayout.JAVA_LONG);
    private static final @NotNull MethodHandle HOST_FUNCTION_CALL;

    static {
        try {
            MethodType type = MethodType.methodType(MemorySegment.class, WasmtimeLibrary.class, WasmtimeHostFunction.class, MemorySegment.class,
                                                    MemorySegment.class, MemorySegment.class, long.class);

            HOST_FUNCTION_CALL = MethodHandles.lookup().findStatic(WasmtimeLibrary.class, "callHostFunction", type);
        } catch (ReflectiveOperationException exception) {
            throw new ExceptionInInitializerError(exception);
        }
    }

    /**
     * Loads a wasmtime library file.
     *
     * @param file the library file ({@code wasmtime.dll}, {@code libwasmtime.so} or {@code libwasmtime.dylib})
     * @return the created {@link WasmtimeLibrary} instance, which stays loaded until the process ends
     * @throws IllegalArgumentException if the file does not exist or lacks a function of the runtime
     */
    @SuppressWarnings("restricted")
    public static @NotNull WasmtimeLibrary load(@NotNull Path file) {
        if (!Files.isRegularFile(file)) {
            throw Exceptions.newIllegalArgumentException("The wasmtime library {0} does not exist", file);
        }

        return new WasmtimeLibrary(SymbolLookup.libraryLookup(file, Arena.global()));
    }

    /**
     * Throws a failure of a bound function: a {@link RuntimeException} or {@link Error} as it is, anything else wrapped.
     *
     * @param throwable the failure
     * @return never; the declared type lets callers write {@code throw}
     */
    static @NotNull RuntimeException propagate(@NotNull Throwable throwable) {
        if (throwable instanceof RuntimeException exception) {
            throw exception;
        }

        if (throwable instanceof Error error) {
            throw error;
        }

        throw Exceptions.newIllegalStateException(throwable, "A wasmtime call failed");
    }

    static @NotNull String readByteVector(@NotNull MemorySegment vector) {
        long size = vector.get(ValueLayout.JAVA_LONG, 0);

        if (size == 0) {
            return "";
        }

        return new String(readNativeBytes(vector.get(ValueLayout.ADDRESS, VECTOR_DATA_OFFSET), size), StandardCharsets.UTF_8);
    }

    @SuppressWarnings("restricted")
    private static byte @NotNull [] readNativeBytes(@NotNull MemorySegment address, long size) {
        return address.reinterpret(size).toArray(ValueLayout.JAVA_BYTE);
    }

    private static @NotNull MemorySegment callHostFunction(@NotNull WasmtimeLibrary library, @NotNull WasmtimeHostFunction function,
                                                           @NotNull MemorySegment environment, @NotNull MemorySegment caller,
                                                           @NotNull MemorySegment slots, long slotCount) {
        try {
            function.call(library.reinterpretSlots(slots, slotCount));

            return MemorySegment.NULL;
        } catch (Throwable throwable) {
            return library.newTrap(String.valueOf(throwable));
        }
    }


    private final @NotNull SymbolLookup symbols;

    final @NotNull MethodHandle configNew;
    final @NotNull MethodHandle engineNewWithConfig;
    final @NotNull MethodHandle engineDelete;

    final @Nullable MethodHandle moduleNew;
    final @Nullable MethodHandle moduleSerialize;
    final @NotNull MethodHandle moduleDeserialize;
    final @NotNull MethodHandle moduleDelete;
    final @NotNull MethodHandle moduleImports;
    final @NotNull MethodHandle importTypeVectorDelete;
    final @NotNull MethodHandle importTypeModule;
    final @NotNull MethodHandle importTypeName;
    final @NotNull MethodHandle importTypeType;
    final @NotNull MethodHandle externTypeAsFunctionType;
    final @NotNull MethodHandle functionTypeParameters;
    final @NotNull MethodHandle functionTypeResults;
    final @NotNull MethodHandle functionTypeDelete;
    final @NotNull MethodHandle valueTypeKind;

    final @NotNull MethodHandle linkerNew;
    final @NotNull MethodHandle linkerDelete;
    final @NotNull MethodHandle linkerDefineFunctionUnchecked;
    final @NotNull MethodHandle linkerInstantiate;

    final @NotNull MethodHandle storeNew;
    final @NotNull MethodHandle storeContext;
    final @NotNull MethodHandle storeDelete;
    final @NotNull MethodHandle contextSetFuel;
    final @NotNull MethodHandle contextGetFuel;

    final @NotNull MethodHandle instanceExportGet;
    final @NotNull MethodHandle functionType;
    final @NotNull MethodHandle functionCallUnchecked;
    final @NotNull MethodHandle memoryData;
    final @NotNull MethodHandle memoryDataSize;
    final @NotNull MethodHandle memoryGrow;
    final @NotNull MethodHandle globalGet;
    final @NotNull MethodHandle globalSet;

    final @NotNull MethodHandle errorMessage;
    final @NotNull MethodHandle errorDelete;
    final @NotNull MethodHandle byteVectorDelete;
    final @NotNull MethodHandle trapMessage;
    final @NotNull MethodHandle trapDelete;
    final @NotNull MethodHandle trapCode;
    final @NotNull MethodHandle trapNew;

    private WasmtimeLibrary(@NotNull SymbolLookup symbols) {
        this.symbols = symbols;

        this.configNew           = this.bind("wasm_config_new", FunctionDescriptor.of(ValueLayout.ADDRESS));
        this.engineNewWithConfig = this.bind("wasm_engine_new_with_config", FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS));
        this.engineDelete        = this.bind("wasm_engine_delete", FunctionDescriptor.ofVoid(ValueLayout.ADDRESS));

        this.moduleNew                = this.find("wasmtime_module_new",
                                                  FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS,
                                                                        ValueLayout.JAVA_LONG, ValueLayout.ADDRESS), false);
        this.moduleSerialize          = this.find("wasmtime_module_serialize", FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS,
                                                                                                     ValueLayout.ADDRESS), false);
        this.moduleDeserialize        = this.bind("wasmtime_module_deserialize", FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS,
                                                                                                       ValueLayout.ADDRESS, ValueLayout.JAVA_LONG,
                                                                                                       ValueLayout.ADDRESS));
        this.moduleDelete             = this.bind("wasmtime_module_delete", FunctionDescriptor.ofVoid(ValueLayout.ADDRESS));
        this.moduleImports            = this.bind("wasmtime_module_imports", FunctionDescriptor.ofVoid(ValueLayout.ADDRESS, ValueLayout.ADDRESS));
        this.importTypeVectorDelete   = this.bind("wasm_importtype_vec_delete", FunctionDescriptor.ofVoid(ValueLayout.ADDRESS));
        this.importTypeModule         = this.bind("wasm_importtype_module", FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS));
        this.importTypeName           = this.bind("wasm_importtype_name", FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS));
        this.importTypeType           = this.bind("wasm_importtype_type", FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS));
        this.externTypeAsFunctionType = this.bind("wasm_externtype_as_functype_const", FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS));
        this.functionTypeParameters   = this.bindCritical("wasm_functype_params", FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS));
        this.functionTypeResults      = this.bindCritical("wasm_functype_results", FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS));
        this.functionTypeDelete       = this.bindCritical("wasm_functype_delete", FunctionDescriptor.ofVoid(ValueLayout.ADDRESS));
        this.valueTypeKind            = this.bindCritical("wasm_valtype_kind", FunctionDescriptor.of(ValueLayout.JAVA_BYTE, ValueLayout.ADDRESS));

        this.linkerNew                     = this.bind("wasmtime_linker_new", FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS));
        this.linkerDelete                  = this.bind("wasmtime_linker_delete", FunctionDescriptor.ofVoid(ValueLayout.ADDRESS));
        this.linkerDefineFunctionUnchecked = this.bind("wasmtime_linker_define_func_unchecked",
                                                       FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS,
                                                                             ValueLayout.JAVA_LONG, ValueLayout.ADDRESS, ValueLayout.JAVA_LONG,
                                                                             ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS,
                                                                             ValueLayout.ADDRESS));
        this.linkerInstantiate             = this.find("wasmtime_linker_instantiate",
                                                       FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS,
                                                                             ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS), false);

        this.storeNew       = this.bind("wasmtime_store_new", FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS,
                                                                                    ValueLayout.ADDRESS));
        this.storeContext   = this.bindCritical("wasmtime_store_context", FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS));
        this.storeDelete    = this.bind("wasmtime_store_delete", FunctionDescriptor.ofVoid(ValueLayout.ADDRESS));
        this.contextSetFuel = this.bindCritical("wasmtime_context_set_fuel",
                                                FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.JAVA_LONG));
        this.contextGetFuel = this.bindCritical("wasmtime_context_get_fuel",
                                                FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS));

        this.instanceExportGet     = this.bindCritical("wasmtime_instance_export_get",
                                                       FunctionDescriptor.of(ValueLayout.JAVA_BOOLEAN, ValueLayout.ADDRESS, ValueLayout.ADDRESS,
                                                                             ValueLayout.ADDRESS, ValueLayout.JAVA_LONG, ValueLayout.ADDRESS));
        this.functionType          = this.bindCritical("wasmtime_func_type",
                                                       FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS));
        this.functionCallUnchecked = this.find("wasmtime_func_call_unchecked",
                                               FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS,
                                                                     ValueLayout.ADDRESS, ValueLayout.JAVA_LONG, ValueLayout.ADDRESS), false);
        this.memoryData            = this.bindCritical("wasmtime_memory_data",
                                                       FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS));
        this.memoryDataSize        = this.bindCritical("wasmtime_memory_data_size",
                                                       FunctionDescriptor.of(ValueLayout.JAVA_LONG, ValueLayout.ADDRESS, ValueLayout.ADDRESS));
        this.memoryGrow            = this.bind("wasmtime_memory_grow",
                                               FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS,
                                                                     ValueLayout.JAVA_LONG, ValueLayout.ADDRESS));
        this.globalGet             = this.bindCritical("wasmtime_global_get",
                                                       FunctionDescriptor.ofVoid(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS));
        this.globalSet             = this.bindCritical("wasmtime_global_set",
                                                       FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS,
                                                                             ValueLayout.ADDRESS));

        this.errorMessage     = this.bindCritical("wasmtime_error_message", FunctionDescriptor.ofVoid(ValueLayout.ADDRESS, ValueLayout.ADDRESS));
        this.errorDelete      = this.bindCritical("wasmtime_error_delete", FunctionDescriptor.ofVoid(ValueLayout.ADDRESS));
        this.byteVectorDelete = this.bindCritical("wasm_byte_vec_delete", FunctionDescriptor.ofVoid(ValueLayout.ADDRESS));
        this.trapMessage      = this.bindCritical("wasm_trap_message", FunctionDescriptor.ofVoid(ValueLayout.ADDRESS, ValueLayout.ADDRESS));
        this.trapDelete       = this.bindCritical("wasm_trap_delete", FunctionDescriptor.ofVoid(ValueLayout.ADDRESS));
        this.trapCode         = this.bindCritical("wasmtime_trap_code",
                                                  FunctionDescriptor.of(ValueLayout.JAVA_BOOLEAN, ValueLayout.ADDRESS, ValueLayout.ADDRESS));
        this.trapNew          = this.bindCritical("wasmtime_trap_new",
                                                  FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.JAVA_LONG));
    }

    /**
     * @return {@code true} if this library compiles modules (the full library), {@code false} otherwise
     */
    public boolean supportsCompilation() {
        return this.moduleNew != null;
    }


    /**
     * Binds the setter of a boolean configuration property ({@code wasmtime_config_<property>_set}) if this library has it.
     *
     * @param property the property name, such as {@code consume_fuel}
     * @return the setter, or {@code null} if this library lacks the property
     */
    @Nullable MethodHandle findConfigFlag(@NotNull String property) {
        return this.findConfigProperty(property, FunctionDescriptor.ofVoid(ValueLayout.ADDRESS, ValueLayout.JAVA_BOOLEAN));
    }

    /**
     * Binds the setter of a configuration property ({@code wasmtime_config_<property>_set}) if this library has it.
     *
     * @param property   the property name, such as {@code max_wasm_stack}
     * @param descriptor the descriptor of the setter: the configuration, then the value
     * @return the setter, or {@code null} if this library lacks the property
     */
    @Nullable MethodHandle findConfigProperty(@NotNull String property, @NotNull FunctionDescriptor descriptor) {
        return this.find(CONFIG_PREFIX + property + CONFIG_SUFFIX, descriptor, false);
    }

    /**
     * Creates the upcall stub of a host function, valid as long as the arena.
     *
     * @param function the host function
     * @param arena    the arena that owns the stub
     * @return the stub, a {@code wasmtime_func_unchecked_callback_t}
     */
    @SuppressWarnings("restricted")
    @NotNull MemorySegment createHostFunctionStub(@NotNull WasmtimeHostFunction function, @NotNull Arena arena) {
        MethodHandle target = MethodHandles.insertArguments(HOST_FUNCTION_CALL, 0, this, function);

        return LINKER.upcallStub(target, HOST_FUNCTION_DESCRIPTOR, arena);
    }

    /**
     * Throws the error of a call that returned a {@code wasmtime_error_t}, after deleting it; does nothing for a null error.
     *
     * @param error the returned error
     * @throws WasmtimeException if the error is not null
     */
    void checkError(@NotNull MemorySegment error) {
        if (error.address() == 0) {
            return;
        }

        String message;

        try (Arena arena = Arena.ofConfined()) {
            MemorySegment vector = arena.allocate(VECTOR_SIZE);

            this.errorMessage.invokeExact(error, vector);
            message = readByteVector(vector);
            this.byteVectorDelete.invokeExact(vector);
            this.errorDelete.invokeExact(error);
        } catch (Throwable throwable) {
            throw propagate(throwable);
        }

        throw new WasmtimeException(WasmtimeException.NO_TRAP_CODE, message);
    }

    /**
     * Throws the trap of a call that returned a {@code wasm_trap_t}, after deleting it; does nothing for a null trap.
     *
     * @param trap the returned trap
     * @throws WasmtimeException if the trap is not null
     */
    void checkTrap(@NotNull MemorySegment trap) {
        if (trap.address() == 0) {
            return;
        }

        int code;
        String message;

        try (Arena arena = Arena.ofConfined()) {
            MemorySegment codeOutput = arena.allocate(ValueLayout.JAVA_BYTE);
            MemorySegment vector = arena.allocate(VECTOR_SIZE);

            code = (boolean) this.trapCode.invokeExact(trap, codeOutput) ? Byte.toUnsignedInt(codeOutput.get(ValueLayout.JAVA_BYTE, 0))
                                                                         : WasmtimeException.NO_TRAP_CODE;

            this.trapMessage.invokeExact(trap, vector);
            message = readByteVector(vector);
            this.byteVectorDelete.invokeExact(vector);
            this.trapDelete.invokeExact(trap);
        } catch (Throwable throwable) {
            throw propagate(throwable);
        }

        throw new WasmtimeException(code, message);
    }

    /**
     * Reads a {@code wasm_name_t}.
     *
     * @param name the address of the name
     * @return the name as text
     */
    @NotNull String readName(@NotNull MemorySegment name) {
        return readByteVector(this.reinterpretAddress(name, VECTOR_SIZE));
    }

    /**
     * Reads a {@code wasm_valtype_vec_t}.
     *
     * @param vectorAddress the address of the vector
     * @return the value types in order
     */
    @NotNull List<@NotNull WasmtimeValueType> readValueTypes(@NotNull MemorySegment vectorAddress) {
        MemorySegment vector = this.reinterpretAddress(vectorAddress, VECTOR_SIZE);
        long size = vector.get(ValueLayout.JAVA_LONG, 0);
        MemorySegment data = this.reinterpretAddress(vector.get(ValueLayout.ADDRESS, VECTOR_DATA_OFFSET), size * ValueLayout.ADDRESS.byteSize());

        List<WasmtimeValueType> types = new ArrayList<>((int) size);

        try {
            for (long index = 0; index < size; index++) {
                byte kind = (byte) this.valueTypeKind.invokeExact(data.getAtIndex(ValueLayout.ADDRESS, index));

                types.add(WasmtimeValueType.fromCode(Byte.toUnsignedInt(kind)));
            }
        } catch (Throwable throwable) {
            throw propagate(throwable);
        }

        return types;
    }

    @SuppressWarnings("restricted")
    @NotNull MemorySegment reinterpretSlots(@NotNull MemorySegment slots, long slotCount) {
        return slots.reinterpret(Math.max(1, slotCount) * SLOT_SIZE);
    }

    @SuppressWarnings("restricted")
    @NotNull MemorySegment reinterpretAddress(@NotNull MemorySegment address, long size) {
        return address.reinterpret(size);
    }

    private @NotNull MemorySegment newTrap(@NotNull String message) {
        try (Arena arena = Arena.ofConfined()) {
            byte[] bytes = message.getBytes(StandardCharsets.UTF_8);
            MemorySegment text = arena.allocate(Math.max(1, bytes.length));

            MemorySegment.copy(bytes, 0, text, ValueLayout.JAVA_BYTE, 0, bytes.length);

            return (MemorySegment) this.trapNew.invokeExact(text, (long) bytes.length);
        } catch (Throwable throwable) {
            throw propagate(throwable);
        }
    }

    private @NotNull MethodHandle bind(@NotNull String name, @NotNull FunctionDescriptor descriptor) {
        return this.require(name, this.find(name, descriptor, false));
    }

    /**
     * Binds a function that returns at once and never calls Java back, such as an accessor of fuel, memory, globals, exports, function types,
     * traps and errors, as a critical downcall.
     */
    private @NotNull MethodHandle bindCritical(@NotNull String name, @NotNull FunctionDescriptor descriptor) {
        return this.require(name, this.find(name, descriptor, true));
    }

    private @NotNull MethodHandle require(@NotNull String name, @Nullable MethodHandle handle) {
        if (handle == null) {
            throw Exceptions.newIllegalArgumentException("The wasmtime library lacks {0}", name);
        }

        return handle;
    }

    /**
     * Binds a function of the library.
     *
     * @param name       the function name
     * @param descriptor the function descriptor
     * @param critical   {@code true} for a critical downcall: a function that returns at once and never calls Java back
     * @return the bound function, or {@code null} if the library lacks it
     */
    @SuppressWarnings("restricted")
    private @Nullable MethodHandle find(@NotNull String name, @NotNull FunctionDescriptor descriptor, boolean critical) {
        MemorySegment symbol = this.symbols.find(name).orElse(null);

        if (symbol == null) {
            return null;
        }

        return critical ? LINKER.downcallHandle(symbol, descriptor, Linker.Option.critical(false)) : LINKER.downcallHandle(symbol, descriptor);
    }
}
