package org.fogofwarlabs.sc4j.engine.economy;

import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.movement.MotionState;
import org.fogofwarlabs.sc4j.engine.movement.MovementSystem;
import org.fogofwarlabs.sc4j.engine.order.MutableOrderTarget;
import org.fogofwarlabs.sc4j.engine.order.OrderBehavior;
import org.fogofwarlabs.sc4j.engine.order.OrderContext;
import org.jetbrains.annotations.NotNull;

/**
 * Brings what a worker carries to the nearest drop-off with a harvest system that carries out the gathering trips
 * ({@link HarvestSystem#requireTrips()}) and sends the worker back to its container: the engine default behavior of a worker's return order. A mod
 * registers it for its return order type with the gather order ({@link GatherBehavior}).
 * <p>
 * When the order starts, the nearest drop-off ({@link HarvestSystem#findDropOff}) becomes the order's target unit. Each update: a worker
 * that carries nothing goes back to gathering; a worker whose drop-off is gone looks for the nearest one again and ends the order without one; a
 * worker out of reach walks to the drop-off; a worker in reach delivers ({@link HarvestTrips#deliver}) and gets the gather order on its
 * container. Going back to gathering: a worker whose container still holds resources gets the gather order on it
 * ({@link HarvestSystem#getGatherTarget}); any other gets the gather order at its own position without a container, so that it looks
 * for the nearest container from there.
 * <p>
 * Determinism contract: the behavior draws no random value and allocates nothing.
 */
public final class ReturnResourcesBehavior implements OrderBehavior<OrderContext> {
    private final @NotNull HarvestSystem harvest;
    private final @NotNull HarvestTrips trips;
    private final @NotNull OrderType gatherOrder;

    /**
     * Creates a {@link ReturnResourcesBehavior} instance.
     *
     * @param harvest     the harvest system of the game, which carries out the gathering trips
     * @param gatherOrder the order type a worker gets to go back to its container
     * @throws IllegalStateException if the harvest system carries out no gathering trips
     */
    public ReturnResourcesBehavior(@NotNull HarvestSystem harvest, @NotNull OrderType gatherOrder) {
        this.harvest     = harvest;
        this.trips       = harvest.requireTrips();
        this.gatherOrder = gatherOrder;
    }

    /**
     * Starts the order of a unit when it becomes the unit's current order.
     * <p>
     * The nearest drop-off of the worker's owner becomes the order's target unit.
     *
     * @param context the context of the dispatch
     * @param unit    the unit whose order starts
     */
    @Override
    public void start(@NotNull OrderContext context, @NotNull Unit unit) {
        context.getOrders().setOrderTargetUnit(unit, this.harvest.findDropOff(unit));
    }

    /**
     * Runs the order of one unit for one tick.
     *
     * @param context the context of the dispatch
     * @param unit    the unit whose order runs
     */
    @Override
    public void update(@NotNull OrderContext context, @NotNull Unit unit) {
        Game game = context.getGame();

        if (this.harvest.getCarriedAmount(unit) == 0) {
            this.returnToGathering(context, unit);

            return;
        }

        Unit dropOff = context.getOrders().getOrderTargetUnit(unit);

        if (dropOff == null || dropOff.getOwner() != unit.getOwner()) {
            dropOff = this.harvest.findDropOff(unit);

            context.getOrders().setOrderTargetUnit(unit, dropOff);

            if (dropOff == null) {
                context.getOrders().finishOrder(unit);

                return;
            }
        }

        MovementSystem movement = game.getSystem(MovementSystem.KEY);
        MotionState motion = movement.requireMotionState();

        if (!this.harvest.isInReach(unit, dropOff)) {
            if (motion.getMovementDestinationX(unit) != dropOff.getPositionX() || motion.getMovementDestinationY(unit) != dropOff.getPositionY()) {
                movement.setDestination(unit, dropOff.getPositionX(), dropOff.getPositionY());
            } else if (movement.isAtDestination(unit)) {
                context.getOrders().finishOrder(unit);
            }

            return;
        }

        movement.stop(unit);
        this.trips.deliver(unit);
        this.returnToGathering(context, unit);
    }

    private void returnToGathering(@NotNull OrderContext context, @NotNull Unit unit) {
        Unit container = this.harvest.getGatherTarget(unit);
        MutableOrderTarget target = context.getScratchTarget();

        if (container != null) {
            target.set(container.getPositionX(), container.getPositionY(), container);
        } else {
            target.setNone();
        }

        context.getOrders().assignOrder(unit, this.gatherOrder, target);
    }
}
