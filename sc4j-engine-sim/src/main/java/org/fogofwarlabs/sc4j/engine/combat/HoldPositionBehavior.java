package org.fogofwarlabs.sc4j.engine.combat;

import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.movement.MovementSystem;
import org.fogofwarlabs.sc4j.engine.order.OrderBehavior;
import org.fogofwarlabs.sc4j.engine.order.OrderContext;
import org.fogofwarlabs.sc4j.engine.rules.combat.WeaponMount;
import org.jetbrains.annotations.NotNull;

/**
 * Keeps a unit where it stands and fires at enemies within its weapon range with the combat system: the engine default behavior of a hold
 * position order.
 * {@snippet :
 * behaviors.register(holdPosition, new HoldPositionBehavior(game.getSystem(CombatSystem.KEY)));
 *}
 * <p>
 * When the order starts, the unit stops. Each update keeps the engaged enemy as the order's target unit while the unit can attack it and has it
 * in range ({@link CombatSystem#canAttack}, {@link CombatSystem#isInRange}); otherwise it takes the acquired enemy
 * ({@link CombatSystem#findTarget}) if that one is in range. It fires at the target when the weapon is ready ({@link CombatSystem#fireWeapon}).
 * The unit never moves for an enemy, and the order does not end by itself.
 * <p>
 * Determinism contract: the behavior draws no random value and allocates nothing.
 */
public class HoldPositionBehavior implements OrderBehavior<OrderContext> {
    private final @NotNull CombatSystem combat;

    /**
     * Creates a {@link HoldPositionBehavior} instance.
     *
     * @param combat the combat system of the game
     */
    public HoldPositionBehavior(@NotNull CombatSystem combat) {
        this.combat = combat;
    }

    /**
     * Starts the order of a unit when it becomes the unit's current order.
     * <p>
     * {@link org.fogofwarlabs.sc4j.engine.order.StandardOrderSystem} calls it right after
     * {@link org.fogofwarlabs.sc4j.engine.order.OrderSystem#issue} or {@link org.fogofwarlabs.sc4j.engine.order.OrderSystem#finishOrder} made the
     * order current, with the order's target on the unit.
     * <p>
     * The unit stops where it stands and engages no enemy yet.
     *
     * @param context the context of the dispatch
     * @param unit    the unit whose order starts
     */
    @Override
    public void start(@NotNull OrderContext context, @NotNull Unit unit) {
        context.getOrders().setOrderTargetUnit(unit, null);
        context.getGame().getSystem(MovementSystem.KEY).stop(unit);
    }

    /**
     * Runs the order of one unit for one tick.
     *
     * @param context the context of the dispatch
     * @param unit    the unit whose order runs
     */
    @Override
    public void update(@NotNull OrderContext context, @NotNull Unit unit) {
        Unit target = context.getOrders().findOrderTargetUnit(unit);

        if (target == null || !this.combat.canAttack(unit, target) || !this.combat.isInRange(unit, target)) {
            target = this.combat.findTarget(unit);

            if (target != null && !this.combat.isInRange(unit, target)) {
                target = null;
            }

            context.getOrders().setOrderTargetUnit(unit, target);
        }

        if (target == null) {
            return;
        }

        WeaponMount mount = this.combat.findTargetMount(unit, target);

        if (mount != null) {
            this.combat.fireWeapon(unit, mount, target);
        }
    }
}
