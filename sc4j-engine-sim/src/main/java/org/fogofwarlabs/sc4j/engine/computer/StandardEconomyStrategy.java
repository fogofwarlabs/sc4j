package org.fogofwarlabs.sc4j.engine.computer;

import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;

/**
 * Runs the economy of a computer player by simple rules: the engine default {@link EconomyStrategy}. With a base, every idle worker of the player
 * (its order is its type's idle order, {@link UnitProperties#IDLE_ORDER}) gathers from the resource container nearest to the base within the
 * resource search range ({@link ComputerSettings#getResourceSearchRange()}) with the gather order of the settings, and the base trains a worker
 * while the player has fewer than the worker target and the base's queue is empty, if it may train one now without waiting for capacity. Without a
 * base it does nothing.
 */
public final class StandardEconomyStrategy implements EconomyStrategy {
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
     * Makes this strategy's decisions of one decision of the computer player.
     * <p>
     * Sends the idle workers to gather and trains a worker, as the class description says.
     *
     * @param context what the computer player knows and acts through, refreshed for this decision
     */
    @Override
    public void decide(@NotNull ComputerContext context) {
        Unit base = context.getBase();

        if (base == null) {
            return;
        }

        this.gatherWithIdleWorkers(context, base);
        this.trainWorker(context, base);
    }

    private void gatherWithIdleWorkers(@NotNull ComputerContext context, @NotNull Unit base) {
        EntityPool<Unit> units = context.getGame().getPool(Unit.KIND);
        Player player = context.getPlayer();
        UnitType worker = context.getWorkerType();
        int searchRange = context.getSettings().getResourceSearchRange();

        for (Unit unit = units.getFirstUsed(); unit != null; unit = units.getNextUsed(unit)) {
            if (unit.getOwner() != player || unit.getType() != worker || !context.isIdle(unit)) {
                continue;
            }

            Unit container = context.getHarvest().findResourceContainer(null, base.getPositionX(), base.getPositionY(), searchRange);

            if (container == null) {
                return;
            }

            context.getActions().issueOrder(context.getRequest(), unit, context.getSettings().getGatherOrder(),
                                            context.getScratchTarget().set(container.getPositionX(), container.getPositionY(), container), false);
        }
    }

    private void trainWorker(@NotNull ComputerContext context, @NotNull Unit base) {
        UnitType worker = context.getWorkerType();

        if (worker != null && context.getCount(worker) < context.getSettings().getWorkerTarget() &&
            context.getProduction().getQueueLength(base) < QUEUE_TARGET && context.canTrain(worker, base)) {
            context.getActions().train(context.getRequest(), base, worker);
        }
    }
}
