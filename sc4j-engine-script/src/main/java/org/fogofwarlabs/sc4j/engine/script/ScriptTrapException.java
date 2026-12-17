package org.fogofwarlabs.sc4j.engine.script;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.Serial;

/**
 * Signals that the code of a machine trapped: the call used up its hard fuel limit ({@link ScriptBudget#getHardFuelLimit()}), or the code
 * stopped on a fault or on a failure of a host function. A trap leaves the script state half changed, so the machine returns to its recovery
 * point ({@link ScriptMachine#markRecoveryPoint()}) before this exception reaches the caller; without one the machine refuses every call until a
 * snapshot is restored ({@link ScriptSnapshot#restore}, {@link ScriptMachine#readSnapshot}).
 */
public final class ScriptTrapException extends ScriptException {
    @Serial
    private static final long serialVersionUID = 1L;

    private final boolean outOfFuel;
    private final boolean recovered;

    /**
     * Creates a {@link ScriptTrapException} instance.
     *
     * @param message   the message
     * @param outOfFuel {@code true} if the call used up its hard fuel limit
     * @param recovered {@code true} if the machine returned to its recovery point
     * @param cause     the failure of the host function that ended the code, or {@code null} if there is none
     */
    ScriptTrapException(@NotNull String message, boolean outOfFuel, boolean recovered, @Nullable Throwable cause) {
        super(message, null, cause);

        this.outOfFuel = outOfFuel;
        this.recovered = recovered;
    }

    /**
     * @return {@code true} if the call used up its hard fuel limit, {@code false} if the code trapped for another reason
     */
    public boolean isOutOfFuel() {
        return this.outOfFuel;
    }

    /**
     * @return {@code true} if the machine returned to its recovery point, {@code false} if it needs a restored snapshot before the next call
     */
    public boolean isRecovered() {
        return this.recovered;
    }
}
