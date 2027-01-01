package org.fogofwarlabs.sc4j.engine.script;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.Serial;

/**
 * Signals that a script failed: it threw a value that it did not catch, ran out of memory, or a host function refused a call. The message
 * is the thrown value as text, such as {@code TypeError: x is not a function}, the error name the name of the thrown error, such as
 * {@code TypeError}, and the error message its own message, such as {@code x is not a function}.
 * <p>
 * Thrown by a host function, it becomes an error in the calling script: of the type that its error name names ({@link ScriptErrorType}) with
 * its error message, or an {@code Error} with its message for any other name or none. A host creates one with a message and an error type
 * ({@link #newError}, {@link #newTypeError}, {@link #newRangeError}); only the machine creates instances with a script stack and instances of the
 * subclasses.
 * <p>
 * A host function throws it for a call that the function itself refuses, such as one with an invalid argument. Code that does not declare
 * checked exceptions, and a refusal whose error has properties, use the unchecked {@link ScriptRefusalException}.
 */
public class ScriptException extends Exception {
    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * Creates a {@link ScriptException} instance that a host function throws as an {@code Error} with a formatted message.
     *
     * @param message   the message format
     * @param arguments the arguments used to format the message
     * @return the created {@link ScriptException} instance
     */
    public static @NotNull ScriptException newError(@NotNull String message, @Nullable Object @NotNull ... arguments) {
        return new ScriptException(ScriptErrorType.ERROR, Exceptions.format(message, arguments));
    }

    /**
     * Creates a {@link ScriptException} instance that a host function throws as a {@code TypeError} with a formatted message.
     *
     * @param message   the message format
     * @param arguments the arguments used to format the message
     * @return the created {@link ScriptException} instance
     */
    public static @NotNull ScriptException newTypeError(@NotNull String message, @Nullable Object @NotNull ... arguments) {
        return new ScriptException(ScriptErrorType.TYPE_ERROR, Exceptions.format(message, arguments));
    }

    /**
     * Creates a {@link ScriptException} instance that a host function throws as a {@code RangeError} with a formatted message.
     *
     * @param message   the message format
     * @param arguments the arguments used to format the message
     * @return the created {@link ScriptException} instance
     */
    public static @NotNull ScriptException newRangeError(@NotNull String message, @Nullable Object @NotNull ... arguments) {
        return new ScriptException(ScriptErrorType.RANGE_ERROR, Exceptions.format(message, arguments));
    }


    private final @Nullable String errorName;
    private final @Nullable String errorMessage;
    private final @Nullable String scriptStack;

    /**
     * Creates a {@link ScriptException} instance without an error name or a script stack.
     *
     * @param message the message
     */
    public ScriptException(@NotNull String message) {
        this(null, message, message, null, null);
    }

    /**
     * Creates a {@link ScriptException} instance that a host function throws as an error of a type.
     *
     * @param errorType the type of the error in the calling script
     * @param message   the message
     */
    public ScriptException(@NotNull ScriptErrorType errorType, @NotNull String message) {
        this(errorType.getName(), message, message, null, null);
    }

    /**
     * Creates a {@link ScriptException} instance without an error name or an error message.
     *
     * @param message     the message
     * @param scriptStack the script stack of the thrown error, or {@code null} if it has none
     * @param cause       the failure of the host that ended the script, or {@code null} if there is none
     */
    ScriptException(@NotNull String message, @Nullable String scriptStack, @Nullable Throwable cause) {
        this(null, null, message, scriptStack, cause);
    }

    /**
     * Creates a {@link ScriptException} instance.
     *
     * @param errorName    the name of the thrown error, or {@code null} if it has none
     * @param errorMessage the own message of the thrown error, or {@code null} if it has none
     * @param message      the message
     * @param scriptStack  the script stack of the thrown error, or {@code null} if it has none
     * @param cause        the failure of the host that ended the script, or {@code null} if there is none
     */
    ScriptException(@Nullable String errorName, @Nullable String errorMessage,
                    @NotNull String message, @Nullable String scriptStack, @Nullable Throwable cause) {
        super(message, cause);

        this.errorName    = errorName;
        this.errorMessage = errorMessage;
        this.scriptStack  = scriptStack;
    }

    /**
     * @return the name of the thrown error (the {@code name} of the thrown object or of the type a host function gave), or {@code null} if none
     */
    public @Nullable String findErrorName() {
        return this.errorName;
    }

    /**
     * @return the own message of the thrown error (its {@code message} or the message a host function gave), or {@code null} if none
     */
    public @Nullable String findErrorMessage() {
        return this.errorMessage;
    }

    /**
     * @return the script stack of the thrown error (its {@code stack} property), whose frames {@link ScriptStackFrame#parse} reads, or {@code null} if it has none
     */
    public @Nullable String findScriptStack() {
        return this.scriptStack;
    }
}
