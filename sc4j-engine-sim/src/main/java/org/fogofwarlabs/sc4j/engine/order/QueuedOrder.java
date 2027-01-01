package org.fogofwarlabs.sc4j.engine.order;

import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Reads one order of a unit's queue, after the unit's current order ({@link OrderSystem#getQueuedOrders}). The order system owns the queued
 * orders and changes them; a reader keeps a queued order only until the unit's orders change. Positions are world units.
 */
public interface QueuedOrder {
    /**
     * @return the order type
     */
    @NotNull OrderType getType();

    /**
     * @return the x coordinate of the target point
     */
    int getTargetX();

    /**
     * @return the y coordinate of the target point
     */
    int getTargetY();

    /**
     * @return the target unit, or {@code null} for a point target or a removed target unit
     */
    @Nullable Unit findTargetUnit();

    /**
     * @return the content operand of the order ({@link OrderTarget#findOperand()}), or {@code null} if it has none
     */
    @Nullable ContentType findOperand();
}
