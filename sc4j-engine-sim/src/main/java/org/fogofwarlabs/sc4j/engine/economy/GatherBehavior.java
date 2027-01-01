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
import org.fogofwarlabs.sc4j.engine.spatial.UnitFilter;
import org.jetbrains.annotations.NotNull;

/**
 * Gathers resources from the target container of the current order: the default behavior of a worker's gather order. The harvest system must
 * carry out the gathering trips ({@link HarvestSystem#setGatherTarget}, {@link HarvestSystem#gather}).
 * {@snippet :
 * HarvestSystem harvest = game.getSystem(HarvestSystem.KEY);
 * behaviors.register(gather, new GatherBehavior(harvest, returnResources, 320));
 * behaviors.register(returnResources, new ReturnResourcesBehavior(harvest, gather));
 *}
 * <p>
 * When the order starts, its target unit becomes the worker's container ({@link HarvestSystem#setGatherTarget}). Each update:
 * <ul>
 *     <li>a worker off the map ({@link Unit#isInWorld()}) waits;</li>
 *     <li>a worker that carries resources gets the return order;</li>
 *     <li>a worker without container takes the nearest container within the search range of the order's target point, or ends the order;</li>
 *     <li>a worker out of reach walks to its container ({@link MovementSystem#setDestination}), and ends the order if the container is
 *     unreachable ({@link PathfindingSystem#isReachable}) or it stopped out of reach;</li>
 *     <li>a worker in reach stops and gathers ({@link HarvestSystem#gather}), and gets the return order once its trip is complete.</li>
 * </ul>
 * <p>
 * Determinism contract: the behavior draws no random value and allocates nothing.
 */
public class GatherBehavior implements OrderBehavior<OrderContext> {
    private final @NotNull HarvestSystem harvest;

    private final @NotNull OrderType returnOrder;
    private final int searchRange;

    /**
     * Creates a {@link GatherBehavior} instance.
     *
     * @param harvest     the harvest system of the game
     * @param returnOrder the order type a worker gets to bring what it gathered to a drop-off
     * @param searchRange the distance in world units from the order's target point within which a worker looks for another container
     */
    public GatherBehavior(@NotNull HarvestSystem harvest, @NotNull OrderType returnOrder, int searchRange) {
        this.harvest = harvest;

        this.returnOrder = returnOrder;
        this.searchRange = searchRange;
    }

    /**
     * Starts the order of a unit when it becomes the unit's current order.
     * <p>
     * {@link org.fogofwarlabs.sc4j.engine.order.StandardOrderSystem} calls it right after {@link OrderSystem#issue} or
     * {@link OrderSystem#finishOrder} made the order current, with the order's target on the unit.
     * <p>
     * The order's target unit becomes the worker's container and its gathering trip restarts.
     *
     * @param context the context of the dispatch
     * @param unit    the unit whose order starts
     */
    @Override
    public void start(@NotNull OrderContext context, @NotNull Unit unit) {
        this.harvest.setGatherTarget(unit, context.getOrders().findOrderTargetUnit(unit));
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

        if (!unit.isInWorld()) {
            return;
        }

        if (this.harvest.getCarriedAmount(unit) > 0) {
            context.getOrders().assignOrder(unit, this.returnOrder, context.getScratchTarget().setNone());

            return;
        }

        Unit container = this.harvest.findGatherTarget(unit);

        if (container == null) {
            OrderSystem orders = context.getOrders();

            container = this.harvest.findResourceContainer(null, orders.getOrderTargetX(unit), orders.getOrderTargetY(unit), this.searchRange,
                                                           UnitFilter.ANY);

            if (container == null) {
                context.getOrders().finishOrder(unit);

                return;
            }

            context.getOrders().setOrderTargetUnit(unit, container);
            this.harvest.setGatherTarget(unit, container);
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

        if (this.harvest.gather(unit, container)) {
            context.getOrders().assignOrder(unit, this.returnOrder, context.getScratchTarget().setNone());
        }
    }
}
