package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.engine.entity.EntityRef;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.jetbrains.annotations.NotNull;

/**
 * Holds the decoded payload of one command of a {@link CancelTransformationCommandType}: a reference to the unit whose transformation is cancelled.
 * {@link CancelTransformationCommandType#execute} resolves the reference against the game.
 */
public final class CancelTransformationCommand {
    private final @NotNull EntityRef<Unit> unit;

    /**
     * Creates a {@link CancelTransformationCommand} instance.
     *
     * @param unit the reference to the unit in the game's unit pool
     */
    public CancelTransformationCommand(@NotNull EntityRef<Unit> unit) {
        this.unit = unit;
    }

    /**
     * @return the reference to the unit in the game's unit pool
     */
    public @NotNull EntityRef<Unit> getUnit() {
        return this.unit;
    }
}
