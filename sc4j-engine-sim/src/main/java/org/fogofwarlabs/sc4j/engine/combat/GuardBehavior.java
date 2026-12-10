package org.fogofwarlabs.sc4j.engine.combat;

import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.order.OrderBehavior;
import org.fogofwarlabs.sc4j.engine.order.OrderContext;
import org.jetbrains.annotations.NotNull;

/**
 * Watches for enemies and attacks the first one in acquisition range with the combat system: the engine default behavior of an idle guard
 * order.
 * {@snippet :
 * CombatSystem combat = game.getSystem(CombatSystem.KEY);
 * behaviors.register(guard, new GuardBehavior(combat, attack));
 * behaviors.register(attack, new AttackBehavior(combat));
 *}
 * <p>
 * Each update asks the combat system for a target ({@link CombatSystem#findTarget}) and assigns the attack order on the target it finds.
 * <p>
 * Determinism contract: the behavior draws no random value and allocates nothing.
 */
public final class GuardBehavior implements OrderBehavior<OrderContext> {
    private final @NotNull CombatSystem combat;
    private final @NotNull OrderType attackOrder;

    /**
     * Creates a {@link GuardBehavior} instance.
     *
     * @param combat      the combat system of the game
     * @param attackOrder the order type a unit gets on the target it finds
     */
    public GuardBehavior(@NotNull CombatSystem combat, @NotNull OrderType attackOrder) {
        this.combat      = combat;
        this.attackOrder = attackOrder;
    }

    /**
     * Runs the order of one unit for one tick.
     *
     * @param context the context of the dispatch
     * @param unit    the unit whose order runs
     */
    @Override
    public void update(@NotNull OrderContext context, @NotNull Unit unit) {
        Unit target = this.combat.findTarget(unit);

        if (target != null) {
            context.getOrders().assignOrder(unit, this.attackOrder,
                                            context.getScratchTarget().set(target.getPositionX(), target.getPositionY(), target));
        }
    }
}
