package org.fogofwarlabs.sc4j.engine.script;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.Serial;

/**
 * Signals that a call ran out of memory: an allocation went past the memory limit of the machine
 * ({@link ScriptMachineSettings.Builder#setMemoryLimit}). The machine ended the script with an {@code InternalError}, which no {@code catch} of
 * the script can stop, and stays usable without a restore; the script state may be part way through a change.
 */
public final class ScriptMemoryException extends ScriptException {
    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * Creates a {@link ScriptMemoryException} instance.
     *
     * @param errorName    the name of the error, or {@code null} if it has none
     * @param errorMessage the own message of the error, or {@code null} if it has none
     * @param message      the message
     * @param scriptStack  the script stack of the error, or {@code null} if it has none
     */
    ScriptMemoryException(@Nullable String errorName, @Nullable String errorMessage, @NotNull String message, @Nullable String scriptStack) {
        super(errorName, errorMessage, message, scriptStack, null);
    }
}
