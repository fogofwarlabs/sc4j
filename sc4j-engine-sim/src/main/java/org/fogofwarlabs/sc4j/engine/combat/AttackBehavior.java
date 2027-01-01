package org.fogofwarlabs.sc4j.engine.combat;

import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.movement.MovementSystem;
import org.fogofwarlabs.sc4j.engine.order.OrderBehavior;
import org.fogofwarlabs.sc4j.engine.order.OrderContext;
import org.fogofwarlabs.sc4j.engine.rules.combat.WeaponMount;
import org.jetbrains.annotations.NotNull;

/**
 * Attacks the target unit of the current order with the combat system: the engine default behavior of an attack order.
 * {@snippet :
 * new StandardOrderSystem((game, behaviors) -> behaviors.register(attack, new AttackBehavior(
 * game.getSystem(CombatSystem.KEY))));
 *}
 * <p>
 * Each update ends the order when there is no target or the unit cannot attack it ({@link CombatSystem#canAttack}). A target in range is fired
 * at with the mount for it ({@link CombatSystem#findTargetMount}) whenever the mount is ready ({@link CombatSystem#fireWeapon}); a target out of
 * range is pursued ({@link TargetPursuit#pursue}), and the order ends when the pursuit ends. When the order ends, the unit is set movable
 * ({@link MovementSystem#setImmovable}).
 * <p>
 * Determinism contract: the behavior draws no random value and allocates nothing.
 */
public class AttackBehavior implements OrderBehavior<OrderContext> {
    private final @NotNull CombatSystem combat;
    private final @NotNull TargetPursuit pursuit;

    /**
     * Creates an {@link AttackBehavior} instance with the engine default pursuit.
     *
     * @param combat the combat system of the game
     */
    public AttackBehavior(@NotNull CombatSystem combat) {
        this(combat, new TargetPursuit());
    }

    /**
     * Creates an {@link AttackBehavior} instance.
     *
     * @param combat  the combat system of the game
     * @param pursuit the pursuit of a target out of range
     */
    public AttackBehavior(@NotNull CombatSystem combat, @NotNull TargetPursuit pursuit) {
        this.combat  = combat;
        this.pursuit = pursuit;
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

        if (target == null || !this.combat.canAttack(unit, target) || !this.pursuit.pursue(game, unit, target)) {
            game.getSystem(MovementSystem.KEY).setImmovable(unit, false);
            context.getOrders().finishOrder(unit);

            return;
        }

        WeaponMount mount = this.combat.findTargetMount(unit, target);

        if (mount != null) {
            this.combat.fireWeapon(unit, mount, target);
        }
    }
}
