package org.fogofwarlabs.sc4j.engine.script.wasmtime;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

import java.io.Serial;

/**
 * Signals that a wasmtime call failed: an error of the API (a module that does not validate, a missing import) or a trap of the running code,
 * with the wasmtime trap code when the trap has one.
 */
@ApiStatus.Internal
public final class WasmtimeException extends RuntimeException {
    /**
     * The trap code of a call that ran out of fuel.
     */
    public static final int OUT_OF_FUEL_TRAP_CODE = 11;

    /**
     * The trap code of a failure without one: an API error or a trap raised by a host function.
     */
    public static final int NO_TRAP_CODE = -1;

    @Serial
    private static final long serialVersionUID = 1L;

    private final int trapCode;

    /**
     * Creates a {@link WasmtimeException} instance.
     *
     * @param trapCode the wasmtime trap code, or {@link #NO_TRAP_CODE}
     * @param message  the wasmtime message
     */
    public WasmtimeException(int trapCode, @NotNull String message) {
        super(message);

        this.trapCode = trapCode;
    }

    /**
     * @return the wasmtime trap code, or {@link #NO_TRAP_CODE}
     */
    public int getTrapCode() {
        return this.trapCode;
    }
}
