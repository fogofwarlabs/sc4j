package org.fogofwarlabs.sc4j.example.order;

import org.fogofwarlabs.sc4j.engine.entity.EntityRef;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.jetbrains.annotations.NotNull;

/**
 * Holds the decoded payload of one command of a {@link PauseProductionCommandType}: a reference to the producing unit and whether its queue is
 * paused. {@link PauseProductionCommandType#execute} resolves the reference against the game.
 */
public final class PauseProductionCommand {
    private final @NotNull EntityRef<Unit> producer;
    private final boolean paused;

    /**
     * Creates a {@link PauseProductionCommand} instance.
     *
     * @param producer the reference to the producing unit in the game's unit pool
     * @param paused   whether the producer's queue is paused
     */
    public PauseProductionCommand(@NotNull EntityRef<Unit> producer, boolean paused) {
        this.producer = producer;
        this.paused   = paused;
    }

    /**
     * @return the reference to the producing unit in the game's unit pool
     */
    public @NotNull EntityRef<Unit> getProducer() {
        return this.producer;
    }

    /**
     * @return {@code true} if the command pauses the queue, {@code false} if it resumes it
     */
    public boolean isPaused() {
        return this.paused;
    }
}
