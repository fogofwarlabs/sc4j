package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.engine.entity.EntityRef;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.jetbrains.annotations.NotNull;

/**
 * Holds the decoded payload of one command of a {@link CancelResearchCommandType}: a reference to the producing unit whose research is cancelled.
 * {@link CancelResearchCommandType#execute} resolves the reference against the game.
 */
public final class CancelResearchCommand {
    private final @NotNull EntityRef<Unit> producer;

    /**
     * Creates a {@link CancelResearchCommand} instance.
     *
     * @param producer the reference to the producing unit in the game's unit pool
     */
    public CancelResearchCommand(@NotNull EntityRef<Unit> producer) {
        this.producer = producer;
    }

    /**
     * @return the reference to the producing unit in the game's unit pool
     */
    public @NotNull EntityRef<Unit> getProducer() {
        return this.producer;
    }
}
