package org.fogofwarlabs.sc4j.engine.order;

import org.fogofwarlabs.sc4j.engine.action.GroupOrder;
import org.fogofwarlabs.sc4j.engine.action.PlayerActions;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Chooses the order each unit of a group takes for a requested order ({@link PlayerActions#issueGroupOrder}): for example the order a unit
 * takes for a click on a target (move to a point, attack an enemy, gather from a container), or the unit's own attack order for a general attack.
 * A unit without an order for the request is left out. The resolver gets the group order ({@link GroupOrder}): the request with its player and
 * command, the requested order type, the group's target and the state the game keeps for the group.
 * <p>
 * Determinism contract: a resolution reads the game state and the group order only, changes nothing, draws no random value and allocates
 * nothing.
 */
@FunctionalInterface
public interface OrderResolver {
    /**
     * The resolution that gives every unit the requested order.
     */
    @NotNull OrderResolver REQUESTED = (group, unit) -> group.getOrderType();

    /**
     * Chooses the order a unit of a group order takes.
     *
     * @param group the group order that runs: its request, its requested order type ({@link GroupOrder#getOrderType()}), its target and the state the game keeps for the group
     * @param unit  the unit
     * @return the order type the unit takes, or {@code null} if the unit takes no order for the request
     */
    @Nullable OrderType resolve(@NotNull GroupOrder group, @NotNull Unit unit);
}
