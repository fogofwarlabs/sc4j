package org.fogofwarlabs.sc4j.engine.script.wasmtime;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

import java.lang.foreign.MemorySegment;

/**
 * Represents a host function that a module imports, called with the raw values of its arguments and results.
 */
@ApiStatus.Internal
@FunctionalInterface
public interface WasmtimeHostFunction {
    /**
     * Runs the function. The slots hold the arguments in order, 16 bytes each (an {@code i32} or the bits of an {@code f32} in the low 4 bytes,
     * an {@code i64} or the bits of an {@code f64} in the low 8 bytes); the function writes its results the same way from the first slot on. A
     * thrown exception becomes a trap of the calling code.
     *
     * @param slots the argument and result slots, at least one
     */
    void call(@NotNull MemorySegment slots);
}
