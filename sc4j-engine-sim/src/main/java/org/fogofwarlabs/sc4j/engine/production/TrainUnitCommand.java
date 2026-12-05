package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.engine.entity.EntityRef;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.jetbrains.annotations.NotNull;

/**
 * Holds the decoded payload of one command of a {@link TrainUnitCommandType}: a reference to the producing unit and the index of the unit type
 * in the game content. A command carries the reference and the index, because it is read without a game; {@link TrainUnitCommandType#create}
 * makes them from the objects and {@link TrainUnitCommandType#execute} resolves them against the game.
 */
public final class TrainUnitCommand {
    private final @NotNull EntityRef<Unit> producer;
    private final int unitTypeIndex;

    /**
     * Creates a {@link TrainUnitCommand} instance.
     *
     * @param producer      the reference to the producing unit in the game's unit pool
     * @param unitTypeIndex the index of the unit type in the game content
     */
    public TrainUnitCommand(@NotNull EntityRef<Unit> producer, int unitTypeIndex) {
        this.producer      = producer;
        this.unitTypeIndex = unitTypeIndex;
    }

    /**
     * @return the reference to the producing unit in the game's unit pool
     */
    public @NotNull EntityRef<Unit> getProducer() {
        return this.producer;
    }

    /**
     * @return the index of the unit type in the game content
     */
    public int getUnitTypeIndex() {
        return this.unitTypeIndex;
    }
}
