package org.fogofwarlabs.sc4j.engine.script;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.Serial;

/**
 * Signals that a script failed: it threw a value that it did not catch, ran out of memory, or a host function refused a call. The message
 * is the thrown value as text, such as {@code TypeError: x is not a function}.
 */
public class ScriptException extends Exception {
    @Serial
    private static final long serialVersionUID = 1L;

    private final @Nullable String scriptStack;

    /**
     * Creates a {@link ScriptException} instance without a script stack.
     *
     * @param message the message
     */
    public ScriptException(@NotNull String message) {
        this(message, null, null);
    }

    /**
     * Creates a {@link ScriptException} instance.
     *
     * @param message     the message
     * @param scriptStack the script stack of the thrown error, or {@code null} if it has none
     * @param cause       the failure of the host that ended the script, or {@code null} if there is none
     */
    public ScriptException(@NotNull String message, @Nullable String scriptStack, @Nullable Throwable cause) {
        super(message, cause);

        this.scriptStack = scriptStack;
    }

    /**
     * @return the script stack of the thrown error (its {@code stack} property), or {@code null} if it has none
     */
    public @Nullable String getScriptStack() {
        return this.scriptStack;
    }
}
