package org.fogofwarlabs.sc4j.engine.client.view;

import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.production.ProductionSystem;
import org.fogofwarlabs.sc4j.engine.production.QueueEntry;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Reads the production facet of a unit as the engine default {@link ProductionView}, through the game's {@link ProductionSystem}.
 */
public class StandardProductionView implements ProductionView {
    /**
     * Creates a {@link StandardProductionView} instance for a unit.
     *
     * @param game the game of the unit
     * @param unit the unit
     * @return the created {@link StandardProductionView} instance
     */
    public static @NotNull ProductionView create(@NotNull Game game, @NotNull Unit unit) {
        return new StandardProductionView(unit, game.getSystem(ProductionSystem.KEY));
    }


    private final @NotNull Unit unit;
    private final @NotNull ProductionSystem production;

    /**
     * Creates a {@link StandardProductionView} instance for a unit.
     *
     * @param unit       the unit
     * @param production the production system of the game
     */
    protected StandardProductionView(@NotNull Unit unit, @NotNull ProductionSystem production) {
        this.unit       = unit;
        this.production = production;
    }

    /**
     * @return {@code true} if the unit has an owner and a queue, {@code false} otherwise
     */
    @Override
    public boolean isPresent() {
        return this.unit.findOwner() != null && this.production.getQueueCapacity(this.unit) > 0;
    }

    /**
     * @return how many entries the queue holds at most
     */
    @Override
    public int getQueueCapacity() {
        return this.production.getQueueCapacity(this.unit);
    }

    /**
     * @return how many entries the queue holds
     */
    @Override
    public int getQueueLength() {
        return this.production.getQueueLength(this.unit);
    }

    /**
     * Returns the entries of the queue, front to back; the entry in progress first ({@link ProductionSystem#getQueueEntries}).
     *
     * @return the entries, empty if the queue is
     */
    @Override
    public @NotNull List<@NotNull QueueEntry> getQueueEntries() {
        return this.production.getQueueEntries(this.unit);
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
     * Returns why the front entry waits: the verdict of the capacity it waits for, or {@link ActionVerdict#ALLOWED} if it does not wait.
     *
     * @return the verdict
     */
    @Override
    public @NotNull ActionVerdict getWaitingVerdict() {
        if (this.getQueueLength() == 0 || !this.production.isWaitingForCapacity(this.unit)) {
            return ActionVerdict.ALLOWED;
        }

        return this.production.checkWaiting(this.unit, this.production.getQueueEntries(this.unit).getFirst().getType());
    }
}
