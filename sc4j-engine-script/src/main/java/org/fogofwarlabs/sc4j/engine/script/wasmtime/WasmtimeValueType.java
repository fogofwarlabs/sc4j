package org.fogofwarlabs.sc4j.engine.script.wasmtime;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

/**
 * Lists the Wasm value types of function parameters and results, with their kind codes of the C API ({@code wasm_valkind_t}).
 */
@ApiStatus.Internal
public enum WasmtimeValueType {
    /**
     * The 32-bit integer type.
     */
    I32(0),
    /**
     * The 64-bit integer type.
     */
    I64(1),
    /**
     * The 32-bit floating-point type.
     */
    F32(2),
    /**
     * The 64-bit floating-point type.
     */
    F64(3),
    /**
     * The 128-bit vector type.
     */
    V128(4),
    /**
     * The external reference type.
     */
    EXTERNREF(128),
    /**
     * The function reference type.
     */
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
