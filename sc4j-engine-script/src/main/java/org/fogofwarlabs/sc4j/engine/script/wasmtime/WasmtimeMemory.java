package org.fogofwarlabs.sc4j.engine.script.wasmtime;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;

/**
 * Represents an exported linear memory of an instance.
 */
@ApiStatus.Internal
public final class WasmtimeMemory {
    /**
     * The size of a Wasm memory page in bytes.
     */
    public static final long PAGE_SIZE = 65536;

    private final @NotNull WasmtimeInstance instance;
    private final @NotNull MemorySegment handle;
    private final @NotNull MemorySegment previousSizeOutput;

    WasmtimeMemory(@NotNull WasmtimeInstance instance, @NotNull MemorySegment handle) {
        this.instance           = instance;
        this.handle             = handle;
        this.previousSizeOutput = instance.getArena().allocate(ValueLayout.JAVA_LONG);
    }

    /**
     * @return the size of the memory in bytes, a whole number of pages
     */
    public long getSize() {
        try {
            return (long) this.instance.getLibrary().memoryDataSize.invokeExact(this.instance.getContext(), this.handle);
        } catch (Throwable throwable) {
            throw WasmtimeLibrary.propagate(throwable);
        }
    }

    /**
     * Returns the bytes of the memory, valid until the memory grows or the instance closes.
     *
     * @return the bytes of the memory
     */
    public @NotNull MemorySegment getData() {
        WasmtimeLibrary library = this.instance.getLibrary();

        try {
            MemorySegment data = (MemorySegment) library.memoryData.invokeExact(this.instance.getContext(), this.handle);
            long size = (long) library.memoryDataSize.invokeExact(this.instance.getContext(), this.handle);

            return library.reinterpretAddress(data, size);
        } catch (Throwable throwable) {
            throw WasmtimeLibrary.propagate(throwable);
        }
    }


    /**
     * Grows the memory; the new pages hold zeros.
     *
     * @param pages the number of pages to add
     * @return the number of pages before the growth
     * @throws WasmtimeException if the memory cannot grow by that many pages
     */
    public long grow(long pages) {
        WasmtimeLibrary library = this.instance.getLibrary();

        try {
            library.checkError((MemorySegment) library.memoryGrow.invokeExact(this.instance.getContext(), this.handle, pages, this.previousSizeOutput));
        } catch (Throwable throwable) {
            throw WasmtimeLibrary.propagate(throwable);
        }

        return this.previousSizeOutput.get(ValueLayout.JAVA_LONG, 0);
    }
}
