package org.fogofwarlabs.sc4j.engine.script;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Represents the type of an error that a host function throws in the calling script
 * ({@link ScriptException#ScriptException(ScriptErrorType, String)}, {@link ScriptRefusalException}): the built-in error constructor whose
 * instance the script catches.
 */
public enum ScriptErrorType {
    /**
     * An {@code Error}.
     */
    ERROR(0, "Error"),
    /**
     * A {@code TypeError}.
     */
    TYPE_ERROR(1, "TypeError"),
    /**
     * A {@code RangeError}.
     */
    RANGE_ERROR(2, "RangeError"),
    /**
     * A {@code SyntaxError}.
     */
    SYNTAX_ERROR(3, "SyntaxError"),
    /**
     * A {@code ReferenceError}.
     */
    REFERENCE_ERROR(4, "ReferenceError");

    /**
     * Finds the type of an error name.
     *
     * @param name the error name, such as {@code TypeError}
     * @return the type, or {@code null} if no type has the name
     */
    public static @Nullable ScriptErrorType find(@Nullable String name) {
        for (ScriptErrorType type : values()) {
            if (type.name.equals(name)) {
                return type;
            }
        }

        return null;
    }


    private final int code;
    private final @NotNull String name;

    ScriptErrorType(int code, @NotNull String name) {
        this.code = code;
        this.name = name;
    }

    /**
     * @return the code of the type in the script host, one of the {@code SC4J_ERROR} constants of {@code sc4j-host.c}
     */
    int getCode() {
        return this.code;
    }

    /**
     * @return the name of the error constructor, which is the {@code name} of its errors
     */
    public @NotNull String getName() {
        return this.name;
    }
}
