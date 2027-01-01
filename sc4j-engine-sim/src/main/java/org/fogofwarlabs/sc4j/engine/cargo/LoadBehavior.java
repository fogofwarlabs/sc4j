package org.fogofwarlabs.sc4j.engine.cargo;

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
 * Brings a unit and the target unit of its order together and loads one into the other: the engine behavior of the load order, carried out by
 * the cargo system ({@link CargoSystem#checkLoad}, {@link CargoSystem#load}).
 * {@snippet :
 * behaviors.register(load, new LoadBehavior(game.getSystem(CargoSystem.KEY), LoadBehavior.DEFAULT_REACH));
 *}
 * <p>
 * The unit with the order takes its target in if the target may board it; else it boards its target if it may; else the order ends. The unit
 * with the order walks to its target ({@link MovementSystem#setDestination}) until the gap between their bounds is within the reach; then it
 * stops and the load happens. A container that took its target in ends the order; a unit that boarded ends it unless the load already gave it
 * another order. The order ends, and the unit stops, when it has no target unit, when the target cannot be reached
 * ({@link PathfindingSystem#isReachable}) or when the unit stands still at its destination out of reach.
 * <p>
 * Determinism contract: the behavior draws no random value and allocates nothing.
 */
public class LoadBehavior implements OrderBehavior<OrderContext> {
    /**
     * The gap in world units within which a unit loads in {@link org.fogofwarlabs.sc4j.engine.rules.StandardRuleset}.
     */
    public static final int DEFAULT_REACH = 6;

    private final @NotNull CargoSystem cargo;

    private final int reach;

    /**
     * Creates a {@link LoadBehavior} instance.
     *
     * @param cargo the cargo system of the game
     * @param reach the largest gap in world units between the bounds of the two units at which the load happens, at least {@code 0}
     */
    public LoadBehavior(@NotNull CargoSystem cargo, int reach) {
        this.cargo = cargo;

        this.reach = reach;
    }

    /**
     * Runs the order of one unit for one tick.
     *
     * @param context the context of the dispatch
     * @param unit    the unit whose order runs
     */
    @Override
    public void update(@NotNull OrderContext context, @NotNull Unit unit) {
        OrderSystem orders = context.getOrders();
        Unit target = orders.findOrderTargetUnit(unit);

        if (target == null) {
            this.end(context, unit);

            return;
        }

        boolean carrying = this.cargo.checkLoad(target, unit).isAllowed();

        if (!carrying && !this.cargo.checkLoad(unit, target).isAllowed()) {
            this.end(context, unit);

            return;
        }

        Game game = context.getGame();
        MovementSystem movement = game.getSystem(MovementSystem.KEY);

        if (game.getUnitBounds().getGap(unit, target) > this.reach) {
            MotionState motion = movement.requireMotionState();

            if (!game.getSystem(PathfindingSystem.KEY).isReachable(unit, target.getPositionX(), target.getPositionY())) {
                this.end(context, unit);
            } else if (motion.getMovementDestinationX(unit) != target.getPositionX() ||
                       motion.getMovementDestinationY(unit) != target.getPositionY()) {
                movement.setDestination(unit, target.getPositionX(), target.getPositionY());
            } else if (movement.isAtDestination(unit)) {
                this.end(context, unit);
            }

            return;
        }

        movement.stop(unit);

        if (carrying) {
            this.cargo.load(target, unit);
            orders.finishOrder(unit);

            return;
        }

        OrderType orderType = orders.findOrderType(unit);

        if (this.cargo.load(unit, target) && orders.findOrderType(unit) == orderType) {
            orders.finishOrder(unit);
        }
    }

    private void end(@NotNull OrderContext context, @NotNull Unit unit) {
        context.getGame().getSystem(MovementSystem.KEY).stop(unit);
        context.getOrders().finishOrder(unit);
    }
}
