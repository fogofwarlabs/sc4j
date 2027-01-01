package org.fogofwarlabs.sc4j.engine.combat;

import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.math.IntegerMathUtils;
import org.fogofwarlabs.sc4j.engine.movement.MotionState;
import org.fogofwarlabs.sc4j.engine.movement.MovementSystem;
import org.fogofwarlabs.sc4j.engine.order.*;
import org.fogofwarlabs.sc4j.engine.path.PathfindingSystem;
import org.fogofwarlabs.sc4j.engine.rules.combat.WeaponMount;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Moves a unit to the target point of the current order and fights every enemy it meets on the way with the combat system: the engine default
 * behavior of an attack-move order.
 * {@snippet :
 * behaviors.register(attackMove, new AttackMoveBehavior(game.getSystem(CombatSystem.KEY), 16));
 *}
 * <p>
 * When the order starts, the target point becomes the unit's destination and the order has no target unit. Each update keeps the engaged enemy
 * as the order's target unit: an enemy the unit cannot attack ({@link CombatSystem#canAttack}) is dropped and the unit heads for the target
 * point again; without an engaged enemy the unit acquires one ({@link CombatSystem#findTarget}). An engaged enemy is pursued
 * ({@link TargetPursuit#pursue}) and fired at when the weapon is ready ({@link CombatSystem#fireWeapon}); when the pursuit ends, the enemy
 * is dropped and the unit heads for the target point again.
 * <p>
 * Without an enemy, the order ends and the unit stops when the unit is within the arrival distance of the target point, arrived with its
 * group ({@link GroupArrival#hasArrived}), cannot reach the point, or stands still at its destination or short of the point.
 * <p>
 * Determinism contract: the behavior draws no random value and allocates nothing.
 */
public class AttackMoveBehavior implements OrderBehavior<OrderContext> {
    private final @NotNull CombatSystem combat;
    private final int arrivalDistance;
    private final @Nullable GroupArrival groupArrival;
    private final @NotNull TargetPursuit pursuit;

    /**
     * Creates an {@link AttackMoveBehavior} instance without group arrival.
     *
     * @param combat          the combat system of the game
     * @param arrivalDistance the distance in world units from the target point within which the order ends, at least {@code 0}
     */
    public AttackMoveBehavior(@NotNull CombatSystem combat, int arrivalDistance) {
        this(combat, arrivalDistance, null);
    }

    /**
     * Creates an {@link AttackMoveBehavior} instance with the engine default pursuit.
     *
     * @param combat          the combat system of the game
     * @param arrivalDistance the distance in world units from the target point within which the order ends, at least {@code 0}
     * @param groupArrival    the rule of a unit that arrives with its group, or {@code null} for none
     */
    public AttackMoveBehavior(@NotNull CombatSystem combat, int arrivalDistance, @Nullable GroupArrival groupArrival) {
        this(combat, arrivalDistance, groupArrival, new TargetPursuit());
    }

    /**
     * Creates an {@link AttackMoveBehavior} instance.
     *
     * @param combat          the combat system of the game
     * @param arrivalDistance the distance in world units from the target point within which the order ends, at least {@code 0}
     * @param groupArrival    the rule of a unit that arrives with its group, or {@code null} for none
     * @param pursuit         the pursuit of an engaged enemy
     */
    public AttackMoveBehavior(@NotNull CombatSystem combat, int arrivalDistance, @Nullable GroupArrival groupArrival,
                              @NotNull TargetPursuit pursuit) {
        this.combat          = combat;
        this.arrivalDistance = arrivalDistance;
        this.groupArrival    = groupArrival;
        this.pursuit         = pursuit;
    }

    /**
     * Starts the order of a unit when it becomes the unit's current order.
     * <p>
     * {@link StandardOrderSystem} calls it right after {@link OrderSystem#issue} or
     * {@link OrderSystem#finishOrder} made the order current, with the order's target on the unit.
     * <p>
     * The target point becomes the unit's destination and the order engages no enemy yet.
     *
     * @param context the context of the dispatch
     * @param unit    the unit whose order starts
     */
    @Override
    public void start(@NotNull OrderContext context, @NotNull Unit unit) {
        OrderSystem orders = context.getOrders();

        orders.setOrderTargetUnit(unit, null);
        context.getGame().getSystem(MovementSystem.KEY).setDestination(unit, orders.getOrderTargetX(unit), orders.getOrderTargetY(unit));
    }

    /**
     * Runs the order of one unit for one tick.
     *
     * @param context the context of the dispatch
     * @param unit    the unit whose order runs
     */
    @Override
    public void update(@NotNull OrderContext context, @NotNull Unit unit) {
        if (this.engage(context, unit)) {
            return;
        }

        if (this.hasArrived(context, unit)) {
            context.getGame().getSystem(MovementSystem.KEY).stop(unit);
            context.getOrders().finishOrder(unit);
        }
    }

    /**
     * Fights the engaged or an acquired enemy, or heads the unit for the target point again when it fights none.
     *
     * @param context the context of the dispatch
     * @param unit    the unit whose order runs
     * @return {@code true} if the unit fights an enemy in this tick, {@code false} if it moves to the target point
     */
    boolean engage(@NotNull OrderContext context, @NotNull Unit unit) {
        MovementSystem movement = context.getGame().getSystem(MovementSystem.KEY);
        Unit target = context.getOrders().findOrderTargetUnit(unit);

        if (target != null && !this.combat.canAttack(unit, target)) {
            target = null;

            this.resume(context, movement, unit);
        }

        if (target == null) {
            target = this.combat.findTarget(unit);

            if (target == null) {
                this.resumeAfterFight(context, movement, unit);

                return false;
            }

            context.getOrders().setOrderTargetUnit(unit, target);
        }

        if (!this.pursuit.pursue(context.getGame(), unit, target)) {
            this.resume(context, movement, unit);

            return false;
        }

        WeaponMount mount = this.combat.findTargetMount(unit, target);

        if (mount != null) {
            this.combat.fireWeapon(unit, mount, target);
        }

        return true;
    }

    /**
     * Checks whether a unit that fights no enemy has reached the target point, and heads it there again when it moves elsewhere. The unit has
     * arrived when it is within the arrival distance of the target point, arrived with its group, cannot reach it
     * ({@link PathfindingSystem#isReachable}) or stands still at its destination or where the movement stopped it.
     *
     * @param context the context of the dispatch
     * @param unit    the unit whose order runs
     * @return {@code true} if the unit has arrived, {@code false} otherwise
     */
    boolean hasArrived(@NotNull OrderContext context, @NotNull Unit unit) {
        MovementSystem movement = context.getGame().getSystem(MovementSystem.KEY);
        MotionState motion = movement.requireMotionState();
        int targetX = context.getOrders().getOrderTargetX(unit);
        int targetY = context.getOrders().getOrderTargetY(unit);

        if (IntegerMathUtils.isWithinDistance(unit.getPositionX(), unit.getPositionY(), targetX, targetY, this.arrivalDistance)) {
            return true;
        }

        Game game = context.getGame();
        GroupArrival group = this.groupArrival;

        if (group != null && group.hasArrived(game, unit, targetX, targetY)) {
            return true;
        }

        if (!game.getSystem(PathfindingSystem.KEY).isReachable(unit, targetX, targetY)) {
            return true;
        }

        if (motion.getMovementDestinationX(unit) != targetX || motion.getMovementDestinationY(unit) != targetY) {
            // A unit standing still with another destination was stopped short of the point.
            if (movement.isAtDestination(unit)) {
                return true;
            }

            movement.setDestination(unit, targetX, targetY);

            return false;
        }

        return movement.isAtDestination(unit);
    }

    /**
     * Heads a unit for the target point again when its last fight left it heading elsewhere.
     */
    private void resumeAfterFight(@NotNull OrderContext context, @NotNull MovementSystem movement, @NotNull Unit unit) {
        OrderSystem orders = context.getOrders();
        MotionState motion = movement.requireMotionState();

        if (motion.getMovementDestinationX(unit) != orders.getOrderTargetX(unit) ||
            motion.getMovementDestinationY(unit) != orders.getOrderTargetY(unit)) {
            this.resume(context, movement, unit);
        }
    }

    private void resume(@NotNull OrderContext context, @NotNull MovementSystem movement, @NotNull Unit unit) {
        OrderSystem orders = context.getOrders();

        orders.setOrderTargetUnit(unit, null);
        movement.setDestination(unit, orders.getOrderTargetX(unit), orders.getOrderTargetY(unit));
    }
}
