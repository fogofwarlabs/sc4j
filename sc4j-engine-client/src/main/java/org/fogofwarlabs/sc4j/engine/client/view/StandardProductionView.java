package org.fogofwarlabs.sc4j.engine.client.view;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.production.ProductionSystem;
import org.jetbrains.annotations.NotNull;

/**
 * Reads the production queue of one engine unit through the game's {@link ProductionSystem}: the engine default {@link ProductionView}. The
 * progress comes from the front entry's remaining and total time, the waiting verdict from {@link ProductionSystem#checkWaiting} while the system
 * holds the front entry back ({@link ProductionSystem#isWaitingForCapacity}).
 */
final class StandardProductionView implements ProductionView {
    /**
     * Creates the production facet of a unit: a {@link StandardProductionView} instance over the game's production system.
     *
     * @param game the game of the unit
     * @param unit the unit
     * @return the created {@link StandardProductionView} instance
     */
    static @NotNull ProductionView create(@NotNull Game game, @NotNull Unit unit) {
        return new StandardProductionView(unit, game.getSystem(ProductionSystem.KEY));
    }


    private final @NotNull Unit unit;
    private final @NotNull ProductionSystem production;

    private StandardProductionView(@NotNull Unit unit, @NotNull ProductionSystem production) {
        this.unit       = unit;
        this.production = production;
    }

    /**
     * @return {@code true} if the unit has an owner and a queue, {@code false} otherwise
     */
    @Override
    public boolean isPresent() {
        return this.unit.getOwner() != null && this.production.getQueueCapacity(this.unit) > 0;
    }

    /**
     * @return how many entries the queue holds at most
     */
    @Override
    public int getQueueCapacity() {
        return this.production.getQueueCapacity(this.unit);
    }

    /**
     * @return how many entries the queue holds now
     */
    @Override
    public int getQueueLength() {
        return this.production.getQueueLength(this.unit);
    }

    /**
     * Returns the unit type of one entry of the queue, the entry in progress in slot {@code 0}.
     *
     * @param slot the queue slot, below the queue length
     * @return the unit type
     * @throws IndexOutOfBoundsException if the slot is not below the queue length
     */
    @Override
    public @NotNull UnitType getQueuedType(int slot) {
        if (slot < 0 || slot >= this.getQueueLength()) {
            throw Exceptions.newIndexOutOfBoundsException("No queue entry {0}; the queue holds {1}.", slot, this.getQueueLength());
        }

        return this.production.getQueuedType(this.unit, slot);
    }

    /**
     * @return how far the front entry is, from {@code 0} (not started) to {@code 1} (done)
     */
    @Override
    public float getProgress() {
        if (this.getQueueLength() == 0 || !this.production.isQueueStarted(this.unit)) {
            return 0;
        }

        int totalTime = this.production.getQueueTotalTime(this.unit);

        if (totalTime <= 0) {
            return 1;
        }

        int remaining = Math.min(this.production.getQueueRemainingTime(this.unit), totalTime);

        return (float) (totalTime - remaining) / totalTime;
    }

    /**
     * Returns why the front entry waits, as the game's rules say: the verdict of the capacity the entry waits for, {@link ActionVerdict#ALLOWED}
     * while it does not wait.
     *
     * @return the verdict
     */
    @Override
    public @NotNull ActionVerdict getWaitingVerdict() {
        if (this.getQueueLength() == 0 || !this.production.isWaitingForCapacity(this.unit)) {
            return ActionVerdict.ALLOWED;
        }

        return this.production.checkWaiting(this.unit, this.production.getQueuedType(this.unit, 0));
    }
}
