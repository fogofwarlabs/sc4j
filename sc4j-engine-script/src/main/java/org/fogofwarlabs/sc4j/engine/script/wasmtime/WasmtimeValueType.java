package org.fogofwarlabs.sc4j.engine.script.wasmtime;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

/**
 * Lists the Wasm value types of function parameters and results, with their kind codes of the C API ({@code wasm_valkind_t}).
 */
@ApiStatus.Internal
public enum WasmtimeValueType {
    I32(0),
    I64(1),
    F32(2),
    F64(3),
    V128(4),
    EXTERNREF(128),
    FUNCREF(129);

    /**
     * Finds the value type of a kind code.
     *
     * @param code the kind code
     * @return the value type
     * @throws IllegalArgumentException if no value type has the code
     */
    public static @NotNull WasmtimeValueType fromCode(int code) {
        for (WasmtimeValueType type : values()) {
            if (type.code == code) {
                return type;
            }
        }

        throw Exceptions.newIllegalArgumentException("Unknown Wasm value kind {0}", code);
    }


    private final int code;

    WasmtimeValueType(int code) {
        this.code = code;
    }

    /**
     * @return the kind code of the C API
     */
    public int getCode() {
        return this.code;
    }
}
