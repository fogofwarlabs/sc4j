package org.fogofwarlabs.sc4j.engine.order;

import org.fogofwarlabs.sc4j.engine.action.ActionRequest;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.content.definition.OrderProperties;
import org.fogofwarlabs.sc4j.engine.content.table.TypeTable;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.content.value.OrderTargetKind;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.rules.requirement.RequirementAction;
import org.fogofwarlabs.sc4j.engine.rules.requirement.RequirementResult;
import org.fogofwarlabs.sc4j.engine.rules.requirement.RequirementSystem;
import org.jetbrains.annotations.NotNull;

/**
 * Checks orders by the order type properties of the content and the game's requirements: the engine default {@link OrderValidator}. In this order,
 * it refuses:
 * <ul>
 *     <li>a unit without owner or not in the game, or an order type the content does not have ({@link ActionVerdict#UNSUPPORTED});</li>
 *     <li>a target without what the order type's {@link OrderProperties#TARGET_KIND} needs (a point or a unit for {@link OrderTargetKind#POINT}
 *     and {@link OrderTargetKind#POINT_OR_UNIT}, a unit for {@link OrderTargetKind#UNIT}), or a target unit that is not in the game
 *     ({@link ActionVerdict#INVALID_TARGET});</li>
 *     <li>a queued order of a type that is not {@link OrderProperties#QUEUEABLE} ({@link ActionVerdict#NOT_QUEUEABLE});</li>
 *     <li>an order that would replace a current order whose type is not {@link OrderProperties#INTERRUPTIBLE} ({@link ActionVerdict#BUSY});</li>
 *     <li>an order whose {@link RequirementAction#ISSUE_ORDER} requirement for the unit's owner, with the unit as actor, is not met.</li>
 * </ul>
 * The target kinds are constant per content and read once; queueable and interruptible are read from the game's order type table, so a game may
 * change them. Every request gets the same checks, whatever command carries it and whether it is a preview; the operand of the target is not
 * checked.
 */
public final class StandardOrderValidator implements OrderValidator {
    private static boolean isTaken(@NotNull OrderTargetKind kind, @NotNull OrderTarget target) {
        return switch (kind) {
            case NONE -> true;
            case POINT, POINT_OR_UNIT -> !target.isNone();
            case UNIT -> target.hasUnit();
        };
    }

    private final @NotNull RequirementSystem requirements;
    private final @NotNull OrderSystem orders;

    private final @NotNull TypeRegistry<OrderType> orderTypes;
    private final @NotNull TypeTable<OrderType> orderTable;
    private final @NotNull OrderTargetKind @NotNull [] targetKinds;

    /**
     * Creates a {@link StandardOrderValidator} instance for a game whose systems exist, usually when its order system is attached.
     *
     * @param game the game
     */
    public StandardOrderValidator(@NotNull Game game) {
        TypeRegistry<OrderType> types = game.getContent().getDefinition().getTypes(OrderType.KIND);
        TypeTable<OrderType> table = game.getContent().getTable(OrderType.KIND);
        OrderTargetKind[] kinds = new OrderTargetKind[types.getCount()];

        for (int index = 0; index < kinds.length; index++) {
            kinds[index] = table.get(OrderProperties.TARGET_KIND, types.get(index));
        }

        this.requirements = game.getSystem(RequirementSystem.KEY);
        this.orders       = game.getSystem(OrderSystem.KEY);

        this.orderTypes  = types;
        this.orderTable  = table;
        this.targetKinds = kinds;
    }

    /**
     * Checks whether a unit may take an order now.
     * <p>
     * Checks as the class description says.
     *
     * @param request   the request of the order: the issuing player, the command that carries it and whether it is a preview
     * @param unit      the unit
     * @param orderType the order type
     * @param target    what the order is aimed at, with its operand
     * @param queued    whether the order is appended after the unit's orders instead of replacing them
     * @return {@link ActionVerdict#ALLOWED} if the unit may take the order, else why not
     */
    @Override
    public @NotNull ActionVerdict check(@NotNull ActionRequest request, @NotNull Unit unit, @NotNull OrderType orderType, @NotNull OrderTarget target,
                                        boolean queued) {
        Player owner = unit.getOwner();
        int typeIndex = this.orderTypes.indexOf(orderType);

        if (owner == null || !unit.isInGame() || typeIndex < 0) {
            return ActionVerdict.UNSUPPORTED;
        }

        Unit targetUnit = target.getUnit();

        if (!isTaken(this.targetKinds[typeIndex], target) || targetUnit != null && !targetUnit.isInGame()) {
            return ActionVerdict.INVALID_TARGET;
        }

        if (queued && !this.orderTable.get(OrderProperties.QUEUEABLE, orderType)) {
            return ActionVerdict.NOT_QUEUEABLE;
        }

        OrderType current = this.orders.getOrderType(unit);

        if (!queued && current != null && !this.orderTable.get(OrderProperties.INTERRUPTIBLE, current)) {
            return ActionVerdict.BUSY;
        }

        RequirementResult result = this.requirements.check(RequirementAction.ISSUE_ORDER, orderType, owner, unit);

        return result.isMet() ? ActionVerdict.ALLOWED : ActionVerdict.ofRequirement(result);
    }
}
