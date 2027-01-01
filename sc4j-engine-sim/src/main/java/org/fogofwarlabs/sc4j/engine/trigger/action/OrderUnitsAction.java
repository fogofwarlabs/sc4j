package org.fogofwarlabs.sc4j.engine.trigger.action;

import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.map.WorldRegion;
import org.fogofwarlabs.sc4j.engine.order.MutableOrderTarget;
import org.fogofwarlabs.sc4j.engine.order.OrderSystem;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerContext;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerUnitFilter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Gives the complete units on the map that a filter names an order in place of their orders, in pool order, up to a limit
 * ({@link OrderSystem#assignOrder}). The order is aimed at the current center of a region ({@link TriggerContext#resolveRegion}), or at nothing
 * without one. A unit that does not take the order does not count towards the limit. It does nothing when the filter's player selector names
 * no player of the game, and always finishes.
 */
public final class OrderUnitsAction extends UnitAction {
    private final @NotNull OrderType orderType;
    private final @Nullable WorldRegion destination;

    /**
     * Creates an {@link OrderUnitsAction} instance.
     *
     * @param units       the units ordered
     * @param orderType   the order type
     * @param destination the region the order is aimed at, or {@code null} for an order aimed at nothing
     * @param limit       the largest number of units ordered, {@link #ALL_UNITS} for all
     */
    public OrderUnitsAction(@NotNull TriggerUnitFilter units, @NotNull OrderType orderType, @Nullable WorldRegion destination, int limit) {
        super(units, limit);

        this.orderType   = orderType;
        this.destination = destination;
    }

    /**
     * @return the order type
     */
    public @NotNull OrderType getOrderType() {
        return this.orderType;
    }

    /**
     * @return the region the order is aimed at, or {@code null} for an order aimed at nothing
     */
    public @Nullable WorldRegion findDestination() {
        return this.destination;
    }


    /**
     * Applies the action to one unit the filter names.
     * <p>
     * Assigns the order to a complete unit on the map.
     *
     * @param context the context of the evaluation
     * @param unit    the unit, in the game
     * @return {@code true} if the unit took the order, {@code false} otherwise
     */
    @Override
    protected boolean apply(@NotNull TriggerContext context, @NotNull Unit unit) {
        if (!unit.isInWorld() || !unit.isComplete()) {
            return false;
        }

        OrderSystem orders = context.getGame().getSystem(OrderSystem.KEY);
        MutableOrderTarget target = context.getScratchTarget().setNone();
        WorldRegion region = this.destination;

        if (region != null) {
            WorldRegion area = context.resolveRegion(region);

            target.setPoint(area.getCenterX(), area.getCenterY());
        }

        return orders.assignOrder(unit, this.orderType, target, false).isAllowed();
    }
}
