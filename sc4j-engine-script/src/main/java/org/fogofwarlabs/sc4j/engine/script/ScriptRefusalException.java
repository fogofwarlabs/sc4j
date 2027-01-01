package org.fogofwarlabs.sc4j.engine.script;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.Serial;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Signals that a host function ({@link ScriptFunction}) refused a call: the calling script receives an error of a type with a message and with
 * named properties, such as a code.
 * <p>
 * It is unchecked, so code that a host function calls can throw it without declaring it. A refusal without properties in the function itself
 * can also be a {@link ScriptException}.
 * <p>
 * The properties are assigned to the error object. If script code defined a setter or a read-only property of the same name on a prototype of
 * the error, such as {@code Error.prototype}, the setter runs, and an error of the assignment is thrown in the script instead of the refusal.
 */
public final class ScriptRefusalException extends RuntimeException {
    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * Creates a {@link ScriptRefusalException} instance of an {@code Error} with a formatted message.
     *
     * @param message   the message format
     * @param arguments the arguments used to format the message
     * @return the created {@link ScriptRefusalException} instance
     */
    public static @NotNull ScriptRefusalException newError(@NotNull String message, @Nullable Object @NotNull ... arguments) {
        return new ScriptRefusalException(ScriptErrorType.ERROR, Exceptions.format(message, arguments));
    }

    /**
     * Creates a {@link ScriptRefusalException} instance of a {@code TypeError} with a formatted message.
     *
     * @param message   the message format
     * @param arguments the arguments used to format the message
     * @return the created {@link ScriptRefusalException} instance
     */
    public static @NotNull ScriptRefusalException newTypeError(@NotNull String message, @Nullable Object @NotNull ... arguments) {
        return new ScriptRefusalException(ScriptErrorType.TYPE_ERROR, Exceptions.format(message, arguments));
    }

    /**
     * Creates a {@link ScriptRefusalException} instance of a {@code RangeError} with a formatted message.
     *
     * @param message   the message format
     * @param arguments the arguments used to format the message
     * @return the created {@link ScriptRefusalException} instance
     */
    public static @NotNull ScriptRefusalException newRangeError(@NotNull String message, @Nullable Object @NotNull ... arguments) {
        return new ScriptRefusalException(ScriptErrorType.RANGE_ERROR, Exceptions.format(message, arguments));
    }


    private final @NotNull ScriptErrorType errorType;
    private final transient @NotNull Map<@NotNull String, @NotNull Object> properties;

    /**
     * Creates a {@link ScriptRefusalException} instance without properties.
     *
     * @param errorType the type of the error in the calling script
     * @param message   the message of the error
     */
    public ScriptRefusalException(@NotNull ScriptErrorType errorType, @NotNull String message) {
        super(message);

        this.errorType  = errorType;
        this.properties = new LinkedHashMap<>();
    }

    /**
     * @return the type of the error in the calling script
     */
    public @NotNull ScriptErrorType getErrorType() {
        return this.errorType;
    }

    /**
     * @return an unmodifiable view of the properties of the error by name, in the order in which they are assigned
     */
    public @NotNull Map<@NotNull String, @NotNull Object> getProperties() {
        return Collections.unmodifiableMap(this.properties);
    }

    /**
     * Sets a property of the error.
     *
     * @param name  the name of the property
     * @param value the value by the value rule of {@link ScriptMachine}, {@link ScriptNull#INSTANCE} for {@code null}
     * @return this instance for chaining
     * @throws IllegalArgumentException if scripts do not accept the value
     */
    public @NotNull ScriptRefusalException setProperty(@NotNull String name, @NotNull Object value) {
        ScriptMachine.prepareHostValue(value);

        this.properties.put(name, value);

        return this;
    }
}
