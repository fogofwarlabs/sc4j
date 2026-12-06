package org.fogofwarlabs.sc4j.engine.script.wasmtime;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.util.List;

/**
 * Represents an exported function of an instance, called with raw values through one argument and result buffer.
 */
@ApiStatus.Internal
public final class WasmtimeFunction {
    private final @NotNull WasmtimeInstance instance;
    private final @NotNull MemorySegment handle;

    private final @NotNull List<@NotNull WasmtimeValueType> parameterTypes;
    private final @NotNull List<@NotNull WasmtimeValueType> resultTypes;

    private final long slotCount;
    private final @NotNull MemorySegment slots;
    private final @NotNull MemorySegment trapOutput;

    WasmtimeFunction(@NotNull WasmtimeInstance instance, @NotNull MemorySegment handle, @NotNull List<@NotNull WasmtimeValueType> parameterTypes,
                     @NotNull List<@NotNull WasmtimeValueType> resultTypes) {
        this.instance = instance;
        this.handle   = handle;

        this.parameterTypes = List.copyOf(parameterTypes);
        this.resultTypes    = List.copyOf(resultTypes);

        this.slotCount  = Math.max(1, Math.max(parameterTypes.size(), resultTypes.size()));
        this.slots      = instance.getArena().allocate(this.slotCount * WasmtimeLibrary.SLOT_SIZE);
        this.trapOutput = instance.getArena().allocate(ValueLayout.ADDRESS);
    }

    /**
     * @return the parameter types in order
     */
    public @NotNull List<@NotNull WasmtimeValueType> getParameterTypes() {
        return this.parameterTypes;
    }

    /**
     * @return the result types in order
     */
    public @NotNull List<@NotNull WasmtimeValueType> getResultTypes() {
        return this.resultTypes;
    }


    /**
     * Calls the function.
     *
     * @param arguments the raw arguments in order: an {@code i32} or {@code i64} value, or the bits of an {@code f32} or {@code f64} value
     * @return the first result as a raw value (an {@code i32} sign-extended, an {@code i64}, or the bits of an {@code f32} or {@code f64}), or {@code 0} for none
     * @throws IllegalArgumentException if the argument count is not the parameter count
     * @throws WasmtimeException        if the call traps or fails
     */
    public long call(long @NotNull ... arguments) {
        if (arguments.length != this.parameterTypes.size()) {
            throw Exceptions.newIllegalArgumentException("The function takes {0} arguments, not {1}", this.parameterTypes.size(), arguments.length);
        }

        for (int index = 0; index < arguments.length; index++) {
            this.slots.set(ValueLayout.JAVA_LONG, index * WasmtimeLibrary.SLOT_SIZE, arguments[index]);
        }

        WasmtimeLibrary library = this.instance.getLibrary();

        MemorySegment error;

        this.trapOutput.set(ValueLayout.ADDRESS, 0, MemorySegment.NULL);

        try {
            error = (MemorySegment) library.functionCallUnchecked.invokeExact(this.instance.getContext(), this.handle, this.slots, this.slotCount,
                                                                               this.trapOutput);
        } catch (Throwable throwable) {
            throw WasmtimeLibrary.propagate(throwable);
        }

        MemorySegment trap = this.trapOutput.get(ValueLayout.ADDRESS, 0);

        this.trapOutput.set(ValueLayout.ADDRESS, 0, MemorySegment.NULL);

        library.checkError(error);
        library.checkTrap(trap);

        if (this.resultTypes.isEmpty()) {
            return 0;
        }

        return switch (this.resultTypes.getFirst()) {
            case I32, F32 -> this.slots.get(ValueLayout.JAVA_INT, 0);
            default -> this.slots.get(ValueLayout.JAVA_LONG, 0);
        };
    }
}
