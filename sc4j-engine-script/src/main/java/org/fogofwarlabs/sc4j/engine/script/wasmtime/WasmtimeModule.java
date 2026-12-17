package org.fogofwarlabs.sc4j.engine.script.wasmtime;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.util.ArrayList;
import java.util.List;

/**
 * Holds a compiled Wasm module and the function imports it needs, in the order of its import section.
 */
@ApiStatus.Internal
public final class WasmtimeModule implements AutoCloseable {
    private final @NotNull WasmtimeEngine engine;
    private final @NotNull MemorySegment handle;

    private final @NotNull Arena arena;
    private final @NotNull MemorySegment importVector;

    private final @NotNull List<@NotNull WasmtimeImport> imports;
    private final @NotNull List<@NotNull MemorySegment> importFunctionTypes;

    private boolean closed;

    WasmtimeModule(@NotNull WasmtimeEngine engine, @NotNull MemorySegment handle) {
        this.engine = engine;
        this.handle = handle;

        this.arena        = Arena.ofShared();
        this.importVector = this.arena.allocate(WasmtimeLibrary.VECTOR_SIZE);

        this.imports             = new ArrayList<>();
        this.importFunctionTypes = new ArrayList<>();

        this.closed = false;

        try {
            this.readImports();
        } catch (RuntimeException | Error exception) {
            this.close();

            throw exception;
        }
    }

    /**
     * @return the engine that compiled this module
     */
    public @NotNull WasmtimeEngine getEngine() {
        return this.engine;
    }

    /**
     * @return the function imports in the order of the import section
     */
    public @NotNull List<@NotNull WasmtimeImport> getImports() {
        return List.copyOf(this.imports);
    }

    /**
     * @return the {@code wasmtime_module_t} of this module
     * @throws IllegalStateException if the module is closed
     */
    @NotNull MemorySegment getHandle() {
        this.checkOpen();

        return this.handle;
    }

    /**
     * Returns the {@code wasm_functype_t} of an import, valid until this module is closed.
     *
     * @param index the index of the import in {@link #getImports()}
     * @return the function type
     * @throws IllegalStateException if the module is closed
     */
    @NotNull MemorySegment getImportFunctionType(int index) {
        this.checkOpen();

        return this.importFunctionTypes.get(index);
    }


    /**
     * Serializes the compiled code of the module, which needs the full library. {@link WasmtimeEngine#loadModule} loads it into an engine of
     * the same wasmtime version and configuration on a machine of the target the code was compiled for.
     *
     * @return the bytes of the precompiled module
     * @throws UnsupportedOperationException if the library is the runtime-only one
     * @throws WasmtimeException             if the serialization fails
     */
    public byte @NotNull [] serialize() {
        WasmtimeLibrary library = this.engine.getLibrary();
        MethodHandle moduleSerialize = library.moduleSerialize;

        if (moduleSerialize == null) {
            throw Exceptions.newUnsupportedOperationException("The runtime-only wasmtime library does not serialize modules");
        }

        try (Arena arena = Arena.ofConfined()) {
            MemorySegment vector = arena.allocate(WasmtimeLibrary.VECTOR_SIZE);

            library.checkError((MemorySegment) moduleSerialize.invokeExact(this.getHandle(), vector));

            long size = vector.get(ValueLayout.JAVA_LONG, 0);
            MemorySegment data = library.reinterpretAddress(vector.get(ValueLayout.ADDRESS, WasmtimeLibrary.VECTOR_DATA_OFFSET), size);
            byte[] bytes = data.toArray(ValueLayout.JAVA_BYTE);

            library.byteVectorDelete.invokeExact(vector);

            return bytes;
        } catch (Throwable throwable) {
            throw WasmtimeLibrary.propagate(throwable);
        }
    }

    private void checkOpen() {
        if (this.closed) {
            throw Exceptions.newIllegalStateException("The wasmtime module is closed");
        }
    }

    private void readImports() {
        WasmtimeLibrary library = this.engine.getLibrary();

        try {
            library.moduleImports.invokeExact(this.handle, this.importVector);

            long size = this.importVector.get(ValueLayout.JAVA_LONG, 0);
            MemorySegment data = library.reinterpretAddress(this.importVector.get(ValueLayout.ADDRESS, WasmtimeLibrary.VECTOR_DATA_OFFSET),
                                                            size * ValueLayout.ADDRESS.byteSize());

            for (long index = 0; index < size; index++) {
                MemorySegment importType = data.getAtIndex(ValueLayout.ADDRESS, index);

                String moduleName = library.readName((MemorySegment) library.importTypeModule.invokeExact(importType));
                String name = library.readName((MemorySegment) library.importTypeName.invokeExact(importType));

                MemorySegment externType = (MemorySegment) library.importTypeType.invokeExact(importType);
                MemorySegment functionType = (MemorySegment) library.externTypeAsFunctionType.invokeExact(externType);

                if (functionType.address() == 0) {
                    throw Exceptions.newIllegalArgumentException("The module imports {0}.{1}, which is not a function", moduleName, name);
                }

                List<WasmtimeValueType> parameterTypes = library.readValueTypes((MemorySegment) library.functionTypeParameters.invokeExact(functionType));
                List<WasmtimeValueType> resultTypes = library.readValueTypes((MemorySegment) library.functionTypeResults.invokeExact(functionType));

                this.imports.add(new WasmtimeImport(moduleName, name, parameterTypes, resultTypes));
                this.importFunctionTypes.add(functionType);
            }
        } catch (Throwable throwable) {
            throw WasmtimeLibrary.propagate(throwable);
        }
    }

    /**
     * Deletes the module. Instances created from it stay usable.
     */
    @Override
    public void close() {
        if (this.closed) {
            return;
        }

        this.closed = true;

        WasmtimeLibrary library = this.engine.getLibrary();

        try {
            library.importTypeVectorDelete.invokeExact(this.importVector);
            library.moduleDelete.invokeExact(this.handle);
        } catch (Throwable throwable) {
            throw WasmtimeLibrary.propagate(throwable);
        } finally {
            this.arena.close();
        }
    }
}
