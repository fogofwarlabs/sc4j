package org.fogofwarlabs.sc4j.engine.script.wasmtime;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.function.Function;

/**
 * Holds a store and one instance of a module in it, with the host functions it imports. Every call of an instance must come from one thread
 * at a time.
 */
@ApiStatus.Internal
public final class WasmtimeInstance implements AutoCloseable {
    private final @NotNull WasmtimeLibrary library;

    private final @NotNull Arena arena;
    private final @NotNull MemorySegment store;
    private final @NotNull MemorySegment context;
    private final @NotNull MemorySegment instance;
    private final @NotNull MemorySegment fuelOutput;

    private boolean closed;

    /**
     * Creates a {@link WasmtimeInstance} instance in a new store.
     *
     * @param module   the module
     * @param resolver gives the host function of each import of the module
     * @param fuel     the fuel of the store, which the instantiation uses too
     * @throws IllegalArgumentException if the resolver gives no function for an import or the fuel is negative
     * @throws WasmtimeException        if the instantiation fails or traps
     */
    public WasmtimeInstance(@NotNull WasmtimeModule module,
                            @NotNull Function<? super @NotNull WasmtimeImport, ? extends WasmtimeHostFunction> resolver,
                            long fuel) {
        WasmtimeEngine engine = module.getEngine();

        this.library = engine.getLibrary();

        this.arena = Arena.ofShared();

        try {
            this.store      = (MemorySegment) this.library.storeNew.invokeExact(engine.getHandle(), MemorySegment.NULL, MemorySegment.NULL);
            this.context    = (MemorySegment) this.library.storeContext.invokeExact(this.store);
            this.instance   = this.arena.allocate(WasmtimeLibrary.INSTANCE_SIZE);
            this.fuelOutput = this.arena.allocate(ValueLayout.JAVA_LONG);
        } catch (Throwable throwable) {
            this.arena.close();

            throw WasmtimeLibrary.propagate(throwable);
        }

        this.closed = false;

        try {
            this.setFuel(fuel);
            this.instantiate(module, resolver);
        } catch (RuntimeException | Error exception) {
            this.close();

            throw exception;
        }
    }

    /**
     * Finds an exported function.
     *
     * @param name the export name
     * @return the created {@link WasmtimeFunction} instance
     * @throws IllegalArgumentException if the instance exports no function of that name
     */
    public @NotNull WasmtimeFunction getFunction(@NotNull String name) {
        MemorySegment export = this.findExport(name, WasmtimeLibrary.EXTERN_FUNCTION, "function");
        MemorySegment function = export.asSlice(WasmtimeLibrary.EXTERN_ITEM_OFFSET, WasmtimeLibrary.FUNCTION_SIZE);

        List<WasmtimeValueType> parameterTypes;
        List<WasmtimeValueType> resultTypes;

        try {
            MemorySegment functionType = (MemorySegment) this.library.functionType.invokeExact(this.context, function);

            try {
                parameterTypes = this.library.readValueTypes((MemorySegment) this.library.functionTypeParameters.invokeExact(functionType));
                resultTypes    = this.library.readValueTypes((MemorySegment) this.library.functionTypeResults.invokeExact(functionType));
            } finally {
                this.library.functionTypeDelete.invokeExact(functionType);
            }
        } catch (Throwable throwable) {
            throw WasmtimeLibrary.propagate(throwable);
        }

        return new WasmtimeFunction(this, function, parameterTypes, resultTypes);
    }

    /**
     * Finds an exported memory.
     *
     * @param name the export name
     * @return the created {@link WasmtimeMemory} instance
     * @throws IllegalArgumentException if the instance exports no memory of that name
     */
    public @NotNull WasmtimeMemory getMemory(@NotNull String name) {
        MemorySegment export = this.findExport(name, WasmtimeLibrary.EXTERN_MEMORY, "memory");

        return new WasmtimeMemory(this, export.asSlice(WasmtimeLibrary.EXTERN_ITEM_OFFSET));
    }

    /**
     * Finds an exported global that holds a number.
     *
     * @param name the export name
     * @return the created {@link WasmtimeGlobal} instance
     * @throws IllegalArgumentException if the instance exports no global of that name, or one of a reference or vector type
     */
    public @NotNull WasmtimeGlobal getGlobal(@NotNull String name) {
        MemorySegment export = this.findExport(name, WasmtimeLibrary.EXTERN_GLOBAL, "global");

        return new WasmtimeGlobal(this, export.asSlice(WasmtimeLibrary.EXTERN_ITEM_OFFSET), name);
    }

    /**
     * @return the fuel left in the store
     */
    public long getFuel() {
        try {
            this.library.checkError((MemorySegment) this.library.contextGetFuel.invokeExact(this.context, this.fuelOutput));
        } catch (Throwable throwable) {
            throw WasmtimeLibrary.propagate(throwable);
        }

        return this.fuelOutput.get(ValueLayout.JAVA_LONG, 0);
    }

    /**
     * Sets the fuel of the store; a call traps with {@link WasmtimeException#OUT_OF_FUEL_TRAP_CODE} when it runs out.
     *
     * @param fuel the fuel, not negative
     * @throws IllegalArgumentException if the fuel is negative
     */
    public void setFuel(long fuel) {
        if (fuel < 0) {
            throw Exceptions.newIllegalArgumentException("The fuel {0} is negative", fuel);
        }

        try {
            this.library.checkError((MemorySegment) this.library.contextSetFuel.invokeExact(this.context, fuel));
        } catch (Throwable throwable) {
            throw WasmtimeLibrary.propagate(throwable);
        }
    }

    @NotNull WasmtimeLibrary getLibrary() {
        return this.library;
    }

    @NotNull MemorySegment getContext() {
        return this.context;
    }

    @NotNull Arena getArena() {
        return this.arena;
    }


    private void instantiate(@NotNull WasmtimeModule module,
                             @NotNull Function<? super @NotNull WasmtimeImport, ? extends WasmtimeHostFunction> resolver) {
        List<WasmtimeImport> imports = module.getImports();

        try (Arena callArena = Arena.ofConfined()) {
            MemorySegment linker = (MemorySegment) this.library.linkerNew.invokeExact(module.getEngine().getHandle());

            try {
                for (int index = 0; index < imports.size(); index++) {
                    WasmtimeHostFunction function = resolver.apply(imports.get(index));

                    if (function == null) {
                        throw Exceptions.newIllegalArgumentException("No host function for {0}", imports.get(index));
                    }

                    this.defineImport(linker, imports.get(index), module.getImportFunctionType(index), function, callArena);
                }

                MemorySegment trapOutput = callArena.allocate(ValueLayout.ADDRESS);
                MemorySegment error = (MemorySegment) this.library.linkerInstantiate.invokeExact(linker, this.context, module.getHandle(),
                                                                                                 this.instance, trapOutput);

                this.library.checkError(error);
                this.library.checkTrap(trapOutput.get(ValueLayout.ADDRESS, 0));
            } finally {
                this.library.linkerDelete.invokeExact(linker);
            }
        } catch (Throwable throwable) {
            throw WasmtimeLibrary.propagate(throwable);
        }
    }

    private void defineImport(@NotNull MemorySegment linker, @NotNull WasmtimeImport functionImport, @NotNull MemorySegment functionType,
                              @NotNull WasmtimeHostFunction function, @NotNull Arena callArena) throws Throwable {
        byte[] moduleName = functionImport.getModuleName().getBytes(StandardCharsets.UTF_8);
        byte[] name = functionImport.getName().getBytes(StandardCharsets.UTF_8);

        MemorySegment moduleNameText = callArena.allocateFrom(ValueLayout.JAVA_BYTE, moduleName);
        MemorySegment nameText = callArena.allocateFrom(ValueLayout.JAVA_BYTE, name);
        MemorySegment stub = this.library.createHostFunctionStub(function, this.arena);

        MemorySegment error = (MemorySegment) this.library.linkerDefineFunctionUnchecked.invokeExact(linker, moduleNameText, (long) moduleName.length,
                                                                                                     nameText, (long) name.length, functionType, stub,
                                                                                                     MemorySegment.NULL, MemorySegment.NULL);

        this.library.checkError(error);
    }

    private @NotNull MemorySegment findExport(@NotNull String name, byte kind, @NotNull String kindName) {
        MemorySegment export = this.arena.allocate(WasmtimeLibrary.EXTERN_SIZE);

        try (Arena callArena = Arena.ofConfined()) {
            byte[] bytes = name.getBytes(StandardCharsets.UTF_8);

            MemorySegment nameText = callArena.allocateFrom(ValueLayout.JAVA_BYTE, bytes);

            boolean found = (boolean) this.library.instanceExportGet.invokeExact(this.context, this.instance, nameText, (long) bytes.length, export);

            if (!found || export.get(ValueLayout.JAVA_BYTE, 0) != kind) {
                throw Exceptions.newIllegalArgumentException("The instance exports no {0} {1}", kindName, name);
            }
        } catch (Throwable throwable) {
            throw WasmtimeLibrary.propagate(throwable);
        }

        return export;
    }

    /**
     * Deletes the store with the instance and frees the host function stubs.
     */
    @Override
    public void close() {
        if (this.closed) {
            return;
        }

        this.closed = true;

        try {
            this.library.storeDelete.invokeExact(this.store);
        } catch (Throwable throwable) {
            throw WasmtimeLibrary.propagate(throwable);
        } finally {
            this.arena.close();
        }
    }
}
