package org.fogofwarlabs.sc4j.engine.order;

import org.fogofwarlabs.sc4j.engine.action.ActionRequest;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.action.PlayerActions;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.jetbrains.annotations.NotNull;

/**
 * Decides whether a unit may take an order now: the one check of an order that a player's command, a computer player and the client's buttons
 * share. The order system runs it in {@link OrderSystem#issue(ActionRequest, Unit, OrderType, OrderTarget, boolean)} and
 * {@link OrderSystem#checkOrder}; the player actions check the owner first ({@link PlayerActions#issueOrder}). The orders a behavior or a system
 * moves a unit to by its own rules ({@link OrderSystem#assignOrder}) are not checked.
 * <p>
 * The check gets the request of the order ({@link ActionRequest}): the issuing player, the kind of command that carries it ({@code null} for an
 * action the game takes for the player, such as a computer player's) and whether it is a preview. A game whose commands follow different rules
 * tells them apart by the command; a preview gets the verdict the execution would get now.
 * <p>
 * The engine default is {@link StandardOrderValidator}; a game with rules of its own (for example orders a unit cannot take while it carries
 * something) gives its order system its own validator.
 * <p>
 * Determinism contract: a check changes nothing, draws no random value and allocates nothing, except a refused requirement, whose verdict names
 * the requirement result.
 */
@FunctionalInterface
public interface OrderValidator {
    /**
     * Checks whether a unit may take an order now.
     *
     * @param request   the request of the order: the issuing player, the command that carries it and whether it is a preview
     * @param unit      the unit
     * @param orderType the order type
     * @param target    what the order is aimed at, with its operand
     * @param queued    whether the order is appended after the unit's orders instead of replacing them
     * @return {@link ActionVerdict#ALLOWED} if the unit may take the order, else why not
     */
    @NotNull ActionVerdict check(@NotNull ActionRequest request, @NotNull Unit unit, @NotNull OrderType orderType, @NotNull OrderTarget target,
                                 boolean queued);
}
