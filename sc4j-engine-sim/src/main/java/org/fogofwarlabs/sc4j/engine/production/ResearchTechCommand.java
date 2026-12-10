package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.engine.entity.EntityRef;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.jetbrains.annotations.NotNull;

/**
 * Holds the decoded payload of one command of a {@link ResearchTechCommandType}: a reference to the producing unit and the index of the tech in
 * the game content. {@link ResearchTechCommandType#execute} resolves both against the game.
 */
public final class ResearchTechCommand {
    private final @NotNull EntityRef<Unit> producer;
    private final int techIndex;

    /**
     * Creates a {@link ResearchTechCommand} instance.
     *
     * @param producer  the reference to the producing unit in the game's unit pool
     * @param techIndex the index of the tech in the game content
     */
    public ResearchTechCommand(@NotNull EntityRef<Unit> producer, int techIndex) {
        this.producer  = producer;
        this.techIndex = techIndex;
    }

    /**
     * @return the reference to the producing unit in the game's unit pool
     */
    public @NotNull EntityRef<Unit> getProducer() {
        return this.producer;
    }

    /**
     * @return the index of the tech in the game content
     */
    public int getTechIndex() {
        return this.techIndex;
    }
}
