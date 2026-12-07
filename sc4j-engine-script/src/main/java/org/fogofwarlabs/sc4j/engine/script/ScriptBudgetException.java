package org.fogofwarlabs.sc4j.engine.script;

import org.jetbrains.annotations.NotNull;

import java.io.Serial;

/**
 * Signals that a call reached its step limit ({@link ScriptMachine#setStepLimit}) or used up its soft fuel limit
 * ({@link ScriptMachine#setFuelLimits}): the machine ended the script cleanly, which no {@code catch} of the script can stop, and stays
 * usable without a restore.
 */
public final class ScriptBudgetException extends ScriptException {
    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * Creates a {@link ScriptBudgetException} instance.
     *
     * @param message the message
     */
    public ScriptBudgetException(@NotNull String message) {
        super(message);
    }
}
