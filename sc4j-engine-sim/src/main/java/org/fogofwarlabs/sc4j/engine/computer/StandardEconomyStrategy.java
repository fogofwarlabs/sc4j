package org.fogofwarlabs.sc4j.engine.computer;

import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.spatial.UnitFilter;
import org.jetbrains.annotations.NotNull;

/**
 * Runs the economy of a computer player by simple rules. With a base, every idle worker of the player ({@link UnitProperties#IDLE_ORDER}) gets
 * the gather order of the settings to the resource container nearest to the base within the resource search range
 * ({@link ComputerSettings#getResourceSearchRange()}). The base trains a worker while the player has fewer than the worker target, the base's
 * queue is empty and it may train without waiting for capacity. Without a base it does nothing.
 */
public class StandardEconomyStrategy implements EconomyStrategy {
    /**
     * The queue length below which the base trains another worker.
     */
    private static final int QUEUE_TARGET = 1;

    /**
     * Creates a {@link StandardEconomyStrategy} instance; it keeps no state.
     */
    public StandardEconomyStrategy() {
    }


    /**
     * Makes this strategy's part of one decision of the computer player.
     * <p>
     * Sends the idle workers to gather and trains a worker.
     *
     * @param context what the computer player knows and acts through, refreshed for this decision
     */
    @Override
    public void decide(@NotNull ComputerContext context) {
        Unit base = context.findBase();

        if (base == null) {
            return;
        }

        this.gatherWithIdleWorkers(context, base);
        this.trainWorker(context, base);
    }

    private void gatherWithIdleWorkers(@NotNull ComputerContext context, @NotNull Unit base) {
        EntityPool<Unit> units = context.getGame().getPool(Unit.KIND);
        Player player = context.getPlayer();
        UnitType worker = context.findWorkerType();
        int searchRange = context.getSettings().getResourceSearchRange();

        for (Unit unit = units.findFirstUsed(); unit != null; unit = units.findNextUsed(unit)) {
            if (unit.findOwner() != player || unit.findType() != worker || !unit.isInWorld() || !context.isIdle(unit)) {
                continue;
            }

            Unit container = context.getHarvest().findResourceContainer(null, base.getPositionX(), base.getPositionY(), searchRange, UnitFilter.ANY);

            if (container == null) {
                return;
            }

            context.getActions().issueOrder(context.getRequest(), unit, context.getSettings().getGatherOrder(),
                                            context.getScratchTarget().set(container.getPositionX(), container.getPositionY(), container), false);
        }
    }

    private void trainWorker(@NotNull ComputerContext context, @NotNull Unit base) {
        UnitType worker = context.findWorkerType();

        if (worker != null && context.getCount(worker) < context.getSettings().getWorkerTarget() &&
            context.getProduction().getQueueLength(base) < QUEUE_TARGET && context.canTrain(worker, base)) {
            context.getActions().train(context.getRequest(), base, worker);
        }
    }
}
