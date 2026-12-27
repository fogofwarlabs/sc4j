package org.fogofwarlabs.sc4j.engine.cargo;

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
 * Takes a container to the target point of its order and sets all its passengers down there: the engine behavior of the unload order, carried
 * out by the cargo system ({@link CargoSystem#unloadAll}).
 * {@snippet :
 * behaviors.register(unload, new UnloadBehavior(game.getSystem(CargoSystem.KEY), 24));
 *}
 * <p>
 * A container out of the arrival distance of the point walks to it ({@link MovementSystem#setDestination}); within it, the container stops and
 * sets its passengers down around the point. The order ends, and the container stops, when the passengers are set down, when the container
 * has none, when the point cannot be reached ({@link PathfindingSystem#isReachable}) or when it stands still at its destination out of the
 * arrival distance. The distance is the Euclidean distance between the container position and the point.
 * <p>
 * Determinism contract: the behavior draws no random value and allocates nothing.
 */
public class UnloadBehavior implements OrderBehavior<OrderContext> {
    private final @NotNull CargoSystem cargo;

    private final int arrivalDistance;

    /**
     * Creates an {@link UnloadBehavior} instance.
     *
     * @param cargo           the cargo system of the game
     * @param arrivalDistance the distance in world units from the target point within which the container sets its passengers down
     */
    public UnloadBehavior(@NotNull CargoSystem cargo, int arrivalDistance) {
        this.cargo = cargo;

        this.arrivalDistance = arrivalDistance;
    }

    /**
     * Runs the order of one unit for one tick.
     *
     * @param context the context of the dispatch
     * @param unit    the unit whose order runs
     */
    @Override
    public void update(@NotNull OrderContext context, @NotNull Unit unit) {
        if (this.cargo.getPassengerCount(unit) == 0) {
            this.end(context, unit);

            return;
        }

        Game game = context.getGame();
        OrderSystem orders = context.getOrders();
        MovementSystem movement = game.getSystem(MovementSystem.KEY);
        int x = orders.getOrderTargetX(unit);
        int y = orders.getOrderTargetY(unit);
        long horizontal = (long) x - unit.getPositionX();
        long vertical = (long) y - unit.getPositionY();

        if (horizontal * horizontal + vertical * vertical <= (long) this.arrivalDistance * this.arrivalDistance) {
            movement.stop(unit);
            this.cargo.unloadAll(unit, x, y);
            orders.finishOrder(unit);

            return;
        }

        MotionState motion = movement.requireMotionState();

        if (!game.getSystem(PathfindingSystem.KEY).isReachable(unit, x, y)) {
            this.end(context, unit);
        } else if (motion.getMovementDestinationX(unit) != x || motion.getMovementDestinationY(unit) != y) {
            movement.setDestination(unit, x, y);
        } else if (movement.isAtDestination(unit)) {
            this.end(context, unit);
        }
    }

    private void end(@NotNull OrderContext context, @NotNull Unit unit) {
        context.getGame().getSystem(MovementSystem.KEY).stop(unit);
        context.getOrders().finishOrder(unit);
    }
}
