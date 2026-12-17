package org.fogofwarlabs.sc4j.engine.script.wasmtime;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;

/**
 * Represents an exported global of an instance that holds a number.
 */
@ApiStatus.Internal
public final class WasmtimeGlobal {
    private final @NotNull WasmtimeInstance instance;
    private final @NotNull MemorySegment handle;
    private final @NotNull MemorySegment value;

    private final @NotNull WasmtimeValueType type;

    WasmtimeGlobal(@NotNull WasmtimeInstance instance, @NotNull MemorySegment handle, @NotNull String name) {
        this.instance = instance;
        this.handle   = handle;
        this.value    = instance.getArena().allocate(WasmtimeLibrary.VALUE_SIZE);

        this.type = WasmtimeValueType.fromCode(Byte.toUnsignedInt(this.readValue().get(ValueLayout.JAVA_BYTE, 0)));

        if (this.type != WasmtimeValueType.I32 && this.type != WasmtimeValueType.I64 && this.type != WasmtimeValueType.F32 &&
            this.type != WasmtimeValueType.F64) {
            throw Exceptions.newIllegalArgumentException("The global {0} holds no number", name);
        }
    }

    /**
     * @return the value type of the global
     */
    public @NotNull WasmtimeValueType getType() {
        return this.type;
    }

    /**
     * @return the raw value: an {@code i32} sign-extended, an {@code i64}, or the bits of an {@code f32} or {@code f64}
     */
    public long getValue() {
        MemorySegment current = this.readValue();

        return switch (this.type) {
            case I32, F32 -> current.get(ValueLayout.JAVA_INT, WasmtimeLibrary.VALUE_ITEM_OFFSET);
            default -> current.get(ValueLayout.JAVA_LONG, WasmtimeLibrary.VALUE_ITEM_OFFSET);
        };
    }

    /**
     * Sets the value of a mutable global.
     *
     * @param value the raw value: an {@code i32} in the low bits, an {@code i64}, or the bits of an {@code f32} or {@code f64}
     * @throws WasmtimeException if the global is immutable
     */
    public void setValue(long value) {
        WasmtimeLibrary library = this.instance.getLibrary();

        this.value.set(ValueLayout.JAVA_BYTE, 0, (byte) this.type.getCode());

        switch (this.type) {
            case I32, F32 -> this.value.set(ValueLayout.JAVA_INT, WasmtimeLibrary.VALUE_ITEM_OFFSET, (int) value);
            default -> this.value.set(ValueLayout.JAVA_LONG, WasmtimeLibrary.VALUE_ITEM_OFFSET, value);
        }

        try {
            library.checkError((MemorySegment) library.globalSet.invokeExact(this.instance.getContext(), this.handle, this.value));
        } catch (Throwable throwable) {
            throw WasmtimeLibrary.propagate(throwable);
        }
    }

    private @NotNull MemorySegment readValue() {
        try {
            this.instance.getLibrary().globalGet.invokeExact(this.instance.getContext(), this.handle, this.value);
        } catch (Throwable throwable) {
            throw WasmtimeLibrary.propagate(throwable);
        }

        return this.value;
    }
}
