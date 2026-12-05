package org.fogofwarlabs.sc4j.engine.economy;

import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.movement.MotionState;
import org.fogofwarlabs.sc4j.engine.movement.MovementSystem;
import org.fogofwarlabs.sc4j.engine.order.OrderBehavior;
import org.fogofwarlabs.sc4j.engine.order.OrderContext;
import org.fogofwarlabs.sc4j.engine.order.OrderSystem;
import org.fogofwarlabs.sc4j.engine.path.PathfindingSystem;
import org.jetbrains.annotations.NotNull;

/**
 * Gathers resources from the target container of the current order with a harvest system that carries out the gathering trips
 * ({@link HarvestSystem#requireTrips()}): the engine default behavior of a worker's gather order. A mod registers it for its gather order type with
 * the return order and the range a worker looks for another container in.
 * {@snippet :
 * HarvestSystem harvest = game.getSystem(HarvestSystem.KEY);
 * behaviors.register(gather, new GatherBehavior(harvest, returnResources, 320));
 * behaviors.register(returnResources, new ReturnResourcesBehavior(harvest, gather));
 *}
 * <p>
 * When the order starts, its target unit becomes the worker's container ({@link HarvestTrips#setGatherTarget}). Each update: a worker
 * that carries resources gets the return order; a worker whose container is gone or empty takes the nearest container of the same kind within
 * the search range of the order's target point, or ends the order without one; a worker out of reach walks to its container
 * ({@link MovementSystem#setDestination}) and ends the order when the container's position cannot be reached ({@link PathfindingSystem#isReachable})
 * or it stands still out of reach; a worker in reach stops and gathers ({@link HarvestTrips#gather}), and gets the return order once its trip is
 * complete.
 * <p>
 * Determinism contract: the behavior draws no random value and allocates nothing.
 */
public final class GatherBehavior implements OrderBehavior<OrderContext> {
    private final @NotNull HarvestSystem harvest;
    private final @NotNull HarvestTrips trips;

    private final @NotNull OrderType returnOrder;
    private final int searchRange;

    /**
     * Creates a {@link GatherBehavior} instance.
     *
     * @param harvest     the harvest system of the game, which carries out the gathering trips
     * @param returnOrder the order type a worker gets to bring what it gathered to a drop-off
     * @param searchRange the distance in world units from the order's target point within which a worker looks for another container
     * @throws IllegalStateException if the harvest system carries out no gathering trips
     */
    public GatherBehavior(@NotNull HarvestSystem harvest, @NotNull OrderType returnOrder, int searchRange) {
        this.harvest = harvest;
        this.trips   = harvest.requireTrips();

        this.returnOrder = returnOrder;
        this.searchRange = searchRange;
    }

    /**
     * Starts the order of a unit when it becomes the unit's current order.
     * <p>
     * The order's target unit becomes the worker's container and its gathering trip restarts.
     *
     * @param context the context of the dispatch
     * @param unit    the unit whose order starts
     */
    @Override
    public void start(@NotNull OrderContext context, @NotNull Unit unit) {
        this.trips.setGatherTarget(unit, context.getOrders().getOrderTargetUnit(unit));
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

        if (this.harvest.getCarriedAmount(unit) > 0) {
            context.getOrders().assignOrder(unit, this.returnOrder, context.getScratchTarget().setNone());

            return;
        }

        Unit container = this.harvest.getGatherTarget(unit);

        if (container == null) {
            OrderSystem orders = context.getOrders();

            container = this.harvest.findResourceContainer(null, orders.getOrderTargetX(unit), orders.getOrderTargetY(unit), this.searchRange);

            if (container == null) {
                context.getOrders().finishOrder(unit);

                return;
            }

            context.getOrders().setOrderTargetUnit(unit, container);
            this.trips.setGatherTarget(unit, container);
        }

        MovementSystem movement = game.getSystem(MovementSystem.KEY);
        MotionState motion = movement.requireMotionState();

        if (!this.harvest.isInReach(unit, container)) {
            if (!game.getSystem(PathfindingSystem.KEY).isReachable(unit, container.getPositionX(), container.getPositionY())) {
                context.getOrders().finishOrder(unit);
            } else if (motion.getMovementDestinationX(unit) != container.getPositionX() ||
                       motion.getMovementDestinationY(unit) != container.getPositionY()) {
                movement.setDestination(unit, container.getPositionX(), container.getPositionY());
            } else if (movement.isAtDestination(unit)) {
                context.getOrders().finishOrder(unit);
            }

            return;
        }

        if (motion.getCurrentSpeed(unit) != 0 || !movement.isAtDestination(unit)) {
            movement.stop(unit);
        }

        if (this.trips.gather(unit, container)) {
            context.getOrders().assignOrder(unit, this.returnOrder, context.getScratchTarget().setNone());
        }
    }
}
