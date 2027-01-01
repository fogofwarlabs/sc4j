package org.fogofwarlabs.sc4j.engine.order;

import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.movement.MovementSystem;
import org.jetbrains.annotations.NotNull;

/**
 * Follows the target unit of the current order: the engine default behavior of a follow order.
 * {@snippet :
 * new StandardOrderSystem((game, behaviors) -> behaviors.register(follow, new FollowBehavior(96)));
 *}
 * <p>
 * Each update finishes the order when the target is gone. Otherwise the unit stops within the follow range of its target or moves after it
 * ({@link MovementSystem#setTargetUnit}). Distances are Euclidean distances between unit positions. A game whose units use their target
 * instead, for example by entering it, registers its own behavior for the follow order.
 * <p>
 * Determinism contract: the behavior draws no random value and allocates nothing.
 */
public class FollowBehavior implements OrderBehavior<OrderContext> {
    private final int followRange;

    /**
     * Creates a {@link FollowBehavior} instance.
     *
     * @param followRange the distance in world units within which the unit stops after its target, at least {@code 0}
     */
    public FollowBehavior(int followRange) {
        this.followRange = followRange;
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
        Unit target = context.getOrders().findOrderTargetUnit(unit);

        if (target == null) {
            context.getOrders().finishOrder(unit);

            return;
        }

        long distanceX = target.getPositionX() - unit.getPositionX();
        long distanceY = target.getPositionY() - unit.getPositionY();
        long range = this.followRange;
        MovementSystem movement = game.getSystem(MovementSystem.KEY);

        if (distanceX * distanceX + distanceY * distanceY <= range * range) {
            movement.stop(unit);
        } else {
            movement.setTargetUnit(unit, target);
        }
    }
}
