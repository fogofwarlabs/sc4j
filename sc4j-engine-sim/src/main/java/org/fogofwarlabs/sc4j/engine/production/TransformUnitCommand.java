package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.engine.entity.EntityRef;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.jetbrains.annotations.NotNull;

/**
 * Holds the decoded payload of one command of a {@link TransformUnitCommandType}: a reference to the unit and the index of the target type in the
 * game content. {@link TransformUnitCommandType#execute} resolves both against the game.
 */
public final class TransformUnitCommand {
    private final @NotNull EntityRef<Unit> unit;
    private final int unitTypeIndex;

    /**
     * Creates a {@link TransformUnitCommand} instance.
     *
     * @param unit          the reference to the unit in the game's unit pool
     * @param unitTypeIndex the index of the target type in the game content
     */
    public TransformUnitCommand(@NotNull EntityRef<Unit> unit, int unitTypeIndex) {
        this.unit          = unit;
        this.unitTypeIndex = unitTypeIndex;
    }

    /**
     * @return the reference to the unit in the game's unit pool
     */
    public @NotNull EntityRef<Unit> getUnit() {
        return this.unit;
    }

    /**
     * @return the index of the target type in the game content
     */
    public int getUnitTypeIndex() {
        return this.unitTypeIndex;
    }
}
