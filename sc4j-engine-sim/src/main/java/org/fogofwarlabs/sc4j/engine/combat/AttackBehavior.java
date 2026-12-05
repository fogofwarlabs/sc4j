package org.fogofwarlabs.sc4j.engine.combat;

import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.movement.MovementSystem;
import org.fogofwarlabs.sc4j.engine.order.OrderBehavior;
import org.fogofwarlabs.sc4j.engine.order.OrderContext;
import org.jetbrains.annotations.NotNull;

/**
 * Attacks the target unit of the current order with the standard combat system: the engine default behavior of an attack order. A mod
 * registers it for its attack order type.
 * {@snippet :
 * new StandardOrderSystem((game, behaviors) -> behaviors.register(attack, new AttackBehavior(
 * game.getSystem(CombatSystem.KEY))));
 *}
 * <p>
 * Each update ends the order when there is no target or the unit cannot attack it ({@link CombatSystem#canAttack}); the order system's next
 * order or idle order follows. A target in range is fired at whenever the weapon is ready ({@link CombatSystem#fireWeapon}); a target out
 * of range is pursued ({@link CombatSystem#pursueTarget}), and the order ends when the pursuit ends. When the order ends, the unit can be pushed
 * again ({@link org.fogofwarlabs.sc4j.engine.movement.MotionState#isImmovable}).
 * <p>
 * Determinism contract: the behavior draws no random value and allocates nothing.
 */
public final class AttackBehavior implements OrderBehavior<OrderContext> {
    private final @NotNull CombatSystem combat;

    /**
     * Creates an {@link AttackBehavior} instance.
     *
     * @param combat the combat system of the game
     */
    public AttackBehavior(@NotNull CombatSystem combat) {
        this.combat = combat;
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
        Unit target = context.getOrders().getOrderTargetUnit(unit);

        if (target == null || !this.combat.canAttack(unit, target) || !this.combat.pursueTarget(unit, target)) {
            game.getSystem(MovementSystem.KEY).requireMotionState().setImmovable(unit, false);
            context.getOrders().finishOrder(unit);

            return;
        }

        this.combat.fireWeapon(unit, target);
    }
}
