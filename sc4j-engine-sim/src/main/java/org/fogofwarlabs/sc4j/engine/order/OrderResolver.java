package org.fogofwarlabs.sc4j.engine.order;

import org.fogofwarlabs.sc4j.engine.action.GroupOrder;
import org.fogofwarlabs.sc4j.engine.action.PlayerActions;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Chooses the order each unit of a group takes for a requested order ({@link PlayerActions#issueGroupOrder}), for example a move, attack or
 * gather order for a click on a target. A unit without an order for the request is left out.
 * <p>
 * Determinism contract: a resolution reads the simulation state and the group order only, changes nothing, draws no random value and allocates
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
     * @param group the group order: its request, requested order type ({@link GroupOrder#getOrderType()}), target and group state
     * @param unit  the unit
     * @return the order type the unit takes, or {@code null} if the unit takes no order for the request
     */
    @Nullable OrderType resolve(@NotNull GroupOrder group, @NotNull Unit unit);
}
