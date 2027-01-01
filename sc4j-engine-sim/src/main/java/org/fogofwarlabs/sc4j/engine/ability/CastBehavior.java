package org.fogofwarlabs.sc4j.engine.ability;

import org.fogofwarlabs.sc4j.engine.content.definition.OrderProperties;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.content.value.OrderTargetKind;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.movement.MovementSystem;
import org.fogofwarlabs.sc4j.engine.order.*;
import org.jetbrains.annotations.NotNull;

/**
 * Brings a unit into the range of an ability and uses it there: the default behavior of an ability order.
 * {@snippet :
 * AbilitySystem abilities = game.getSystem(AbilitySystem.KEY);
 * behaviors.register(heal, new CastBehavior(abilities));
 *}
 * <p>
 * An ability aimed at the caster itself (target kind {@link OrderTargetKind#NONE}, {@link OrderProperties#TARGET_KIND}) is used at once where
 * the unit stands. Otherwise the unit moves towards the order's target unit or point until the target is within the range of the ability
 * ({@link AbilitySystem#isInRange}), stops and uses the ability ({@link AbilitySystem#cast}). Each update:
 * <ul>
 *     <li>a unit off the map ({@link Unit#isInWorld()}) waits;</li>
 *     <li>the order ends when the unit may not use the ability on the target ({@link AbilitySystem#check});</li>
 *     <li>a unit with the target in range stops, uses the ability and ends the order;</li>
 *     <li>a unit that arrived at a target point out of range ends the order, and one that arrived at a target unit out of range follows it
 *     again.</li>
 * </ul>
 * <p>
 * Determinism contract: the behavior draws no random value and allocates nothing.
 */
public class CastBehavior implements OrderBehavior<OrderContext> {
    /**
     * Checks whether an ability is aimed at the caster itself: its target kind is {@link OrderTargetKind#NONE}.
     */
    private static boolean isAimedAtCaster(@NotNull Game game, @NotNull OrderType ability) {
        return game.getContent().getTable(OrderType.KIND).get(OrderProperties.TARGET_KIND, ability) == OrderTargetKind.NONE;
    }


    private final @NotNull AbilitySystem abilities;

    /**
     * Creates a {@link CastBehavior} instance.
     *
     * @param abilities the ability system of the game
     */
    public CastBehavior(@NotNull AbilitySystem abilities) {
        this.abilities = abilities;
    }

    /**
     * Starts the order of a unit when it becomes the unit's current order.
     * <p>
     * {@link StandardOrderSystem} calls it right after {@link OrderSystem#issue} or {@link OrderSystem#finishOrder} made the order current, with
     * the order's target on the unit.
     * <p>
     * Sends the unit towards its target unless the ability is aimed at the caster or the target is in range already.
     *
     * @param context the context of the dispatch
     * @param unit    the unit whose order starts
     */
    @Override
    public void start(@NotNull OrderContext context, @NotNull Unit unit) {
        Game game = context.getGame();
        OrderSystem orders = context.getOrders();
        OrderType ability = orders.findOrderType(unit);

        if (ability == null || !unit.isInWorld() || isAimedAtCaster(game, ability)) {
            return;
        }

        MovementSystem movement = game.getSystem(MovementSystem.KEY);
        OrderTarget target = this.readTarget(context, unit);
        Unit targetUnit = target.findUnit();

        if (this.abilities.isInRange(unit, ability, target)) {
            movement.stop(unit);
        } else if (targetUnit != null) {
            movement.setTargetUnit(unit, targetUnit);
        } else {
            movement.setDestination(unit, target.getX(), target.getY());
        }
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
        OrderSystem orders = context.getOrders();
        OrderType ability = orders.findOrderType(unit);

        if (ability == null) {
            orders.finishOrder(unit);

            return;
        }

        if (!unit.isInWorld()) {
            return;
        }

        MovementSystem movement = game.getSystem(MovementSystem.KEY);
        boolean aimedAtCaster = isAimedAtCaster(game, ability);
        OrderTarget target = aimedAtCaster ? OrderTarget.NONE : this.readTarget(context, unit);
        Unit targetUnit = target.findUnit();

        if (!this.abilities.check(unit, ability, target).isAllowed()) {
            movement.stop(unit);
            orders.finishOrder(unit);

            return;
        }

        if (aimedAtCaster || this.abilities.isInRange(unit, ability, target)) {
            movement.stop(unit);
            this.abilities.cast(unit, ability, target);
            orders.finishOrder(unit);
        } else if (movement.isAtDestination(unit) && targetUnit == null) {
            movement.stop(unit);
            orders.finishOrder(unit);
        } else if (movement.isAtDestination(unit)) {
            movement.setTargetUnit(unit, targetUnit);
        }
    }

    /**
     * Reads the target of a unit's current order into the scratch target of the context: the target unit, or else the target point.
     */
    private @NotNull OrderTarget readTarget(@NotNull OrderContext context, @NotNull Unit unit) {
        OrderSystem orders = context.getOrders();
        MutableOrderTarget target = context.getScratchTarget();
        Unit targetUnit = orders.findOrderTargetUnit(unit);

        if (targetUnit != null) {
            return target.setUnit(targetUnit).setOperand(orders.findOrderOperand(unit));
        }

        return target.setPoint(orders.getOrderTargetX(unit), orders.getOrderTargetY(unit)).setOperand(orders.findOrderOperand(unit));
    }
}
