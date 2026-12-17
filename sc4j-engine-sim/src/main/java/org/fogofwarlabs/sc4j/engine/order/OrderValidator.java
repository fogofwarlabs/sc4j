package org.fogofwarlabs.sc4j.engine.order;

import org.fogofwarlabs.sc4j.engine.action.ActionRequest;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.action.PlayerActions;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.jetbrains.annotations.NotNull;

/**
 * Decides whether a unit may take an order. The order system runs the check in
 * {@link OrderSystem#issue(ActionRequest, Unit, OrderType, OrderTarget, boolean)} and {@link OrderSystem#checkOrder}; the player actions check
 * the owner first ({@link PlayerActions#issueOrder}). Orders assigned by a rule ({@link OrderSystem#assignOrder}) are not checked.
 * <p>
 * The request ({@link ActionRequest}) gives the issuing player, the command that carries the order ({@code null} for an action the game takes
 * for the player) and whether it is a preview. A preview gets the verdict the execution would get.
 * <p>
 * The engine default is {@link StandardOrderValidator}.
 * <p>
 * Determinism contract: a check changes nothing, draws no random value and allocates nothing, except a refused requirement, whose verdict names
 * the requirement result.
 */
@FunctionalInterface
public interface OrderValidator {
    /**
     * Checks whether a unit may take an order.
     *
     * @param request   the request of the order
     * @param unit      the unit
     * @param orderType the order type
     * @param target    what the order is aimed at, with its operand
     * @param queued    whether the order is appended after the unit's orders instead of replacing them
     * @return {@link ActionVerdict#ALLOWED} if the unit may take the order, else why not
     */
    @NotNull ActionVerdict check(@NotNull ActionRequest request, @NotNull Unit unit, @NotNull OrderType orderType, @NotNull OrderTarget target,
                                 boolean queued);
}
