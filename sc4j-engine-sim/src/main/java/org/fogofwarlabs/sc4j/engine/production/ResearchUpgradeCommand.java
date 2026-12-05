package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.engine.entity.EntityRef;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.jetbrains.annotations.NotNull;

/**
 * Holds the decoded payload of one command of a {@link ResearchUpgradeCommandType}: a reference to the producing unit and the index of the upgrade
 * in the game content. A command carries the reference and the index, because it is read without a game; {@link ResearchUpgradeCommandType#create}
 * makes them from the objects and {@link ResearchUpgradeCommandType#execute} resolves them against the game.
 */
public final class ResearchUpgradeCommand {
    private final @NotNull EntityRef<Unit> producer;
    private final int upgradeIndex;

    /**
     * Creates a {@link ResearchUpgradeCommand} instance.
     *
     * @param producer     the reference to the producing unit in the game's unit pool
     * @param upgradeIndex the index of the upgrade in the game content
     */
    public ResearchUpgradeCommand(@NotNull EntityRef<Unit> producer, int upgradeIndex) {
        this.producer     = producer;
        this.upgradeIndex = upgradeIndex;
    }

    /**
     * @return the reference to the producing unit in the game's unit pool
     */
    public @NotNull EntityRef<Unit> getProducer() {
        return this.producer;
    }

    /**
     * @return the index of the upgrade in the game content
     */
    public int getUpgradeIndex() {
        return this.upgradeIndex;
    }
}
