package org.fogofwarlabs.sc4j.engine.order;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.event.EventCopier;
import org.fogofwarlabs.sc4j.engine.event.EventType;
import org.fogofwarlabs.sc4j.engine.event.PostEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * Tells that a unit took an order, issued ({@link OrderSystem#issue}) or assigned by a game's rules ({@link OrderSystem#assignOrder}): a replacing
 * order replaced the unit's orders and started, and its start may have ended it already; a queued order is the last of the unit's queue.
 */
public final class OrderIssuedEvent extends PostEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<OrderIssuedEvent> TYPE = EventType.post("orders.order-issued", OrderIssuedEvent.class,
                                                                                   OrderIssuedEvent::new, OrderIssuedEvent::copy);

    /**
     * Copies the values of a published event into a copy ({@link EventCopier}).
     */
    private static void copy(@NotNull OrderIssuedEvent source, @NotNull OrderIssuedEvent target) {
        target.set(source.getUnit(), source.getOrderType(), source.getTarget(), source.isQueued());
    }


    private @Nullable Unit unit;

    private @Nullable OrderType orderType;
    private final @NotNull MutableOrderTarget target;
    private boolean queued;

    /**
     * Creates an {@link OrderIssuedEvent} instance that is not filled.
     */
    private OrderIssuedEvent() {
        this.unit = null;

        this.orderType = null;
        this.target    = new MutableOrderTarget();
        this.queued    = false;
    }

    /**
     * @return the unit that took the order
     * @throws IllegalStateException if the event is not filled
     */
    public @NotNull Unit getUnit() {
        Unit filled = this.unit;

        if (filled == null) {
            throw Exceptions.newIllegalStateException("The event {0} is not filled.", TYPE);
        }

        return filled;
    }

    /**
     * @return the order type the unit took
     * @throws IllegalStateException if the event is not filled
     */
    public @NotNull OrderType getOrderType() {
        OrderType filled = this.orderType;

        if (filled == null) {
            throw Exceptions.newIllegalStateException("The event {0} is not filled.", TYPE);
        }

        return filled;
    }

    /**
     * @return what the order is aimed at, with its operand, as it was given
     */
    public @NotNull OrderTarget getTarget() {
        return this.target;
    }

    /**
     * @return {@code true} if the order was appended after the unit's orders, {@code false} if it replaced them
     */
    public boolean isQueued() {
        return this.queued;
    }


    /**
     * Fills the event.
     *
     * @param unit      the unit that took the order
     * @param orderType the order type
     * @param target    what the order is aimed at, with its operand; the event keeps a copy
     * @param queued    whether the order was appended after the unit's orders instead of replacing them
     * @throws IllegalStateException if the event is not prepared or already published
     */
    public void set(@NotNull Unit unit, @NotNull OrderType orderType, @NotNull OrderTarget target, boolean queued) {
        this.checkFilling();

        this.unit = unit;

        this.orderType = orderType;
        this.queued    = queued;

        this.target.set(target);
    }

    /**
     * Fills the event with a replacing order from the values of its target.
     */
    void set(@NotNull Unit unit, @NotNull OrderType orderType,
             boolean point, int pointX, int pointY, @Nullable Unit targetUnit, @Nullable ContentType operand) {
        this.checkFilling();

        this.unit = unit;

        this.orderType = orderType;
        this.queued    = false;

        this.target.assign(point, pointX, pointY, targetUnit);
        this.target.assignOperand(operand);
    }


    /**
     * @param other the object to compare with
     * @return {@code true} if the other object is an event of the same class with the same values, {@code false} otherwise
     */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof OrderIssuedEvent event &&
               event.unit == this.unit &&
               event.orderType == this.orderType &&
               event.target.equals(this.target) &&
               event.queued == this.queued;
    }

    /**
     * @return the hash of the values
     */
    @Override
    public int hashCode() {
        int hash = Objects.hashCode(this.unit);

        hash = combineHash(hash, this.orderType);
        hash = combineHash(hash, this.target);
        hash = combineHash(hash, this.queued);

        return hash;
    }
}
