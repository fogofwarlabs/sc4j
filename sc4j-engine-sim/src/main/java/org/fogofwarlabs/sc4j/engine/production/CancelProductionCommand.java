package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.engine.entity.EntityRef;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.jetbrains.annotations.NotNull;

/**
 * Holds the decoded payload of one command of a {@link CancelProductionCommandType}: a reference to the producing unit and the queue slot to
 * cancel. A command carries the reference, because it is read without a game; {@link CancelProductionCommandType#create} makes it from the
 * unit and {@link CancelProductionCommandType#execute} resolves it against the game.
 */
public final class CancelProductionCommand {
    private final @NotNull EntityRef<Unit> producer;
    private final int slot;

    /**
     * Creates a {@link CancelProductionCommand} instance.
     *
     * @param producer the reference to the producing unit in the game's unit pool
     * @param slot     the queue slot, {@code 0} up to {@link CancelProductionCommandType#MAXIMUM_SLOT}
     */
    public CancelProductionCommand(@NotNull EntityRef<Unit> producer, int slot) {
        this.producer = producer;
        this.slot     = slot;
    }

    /**
     * @return the reference to the producing unit in the game's unit pool
     */
    public @NotNull EntityRef<Unit> getProducer() {
        return this.producer;
    }

    /**
     * @return the queue slot, ignored for a building under construction
     */
    public int getSlot() {
        return this.slot;
    }
}
