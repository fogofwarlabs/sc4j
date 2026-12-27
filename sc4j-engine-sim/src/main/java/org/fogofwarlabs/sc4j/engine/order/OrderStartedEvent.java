package org.fogofwarlabs.sc4j.engine.order;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.event.EventCopier;
import org.fogofwarlabs.sc4j.engine.event.EventType;
import org.fogofwarlabs.sc4j.engine.event.PostEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * Tells that an order became a unit's current order and starts now: a replacing order, a queued order whose turn came, or the idle order. The
 * events of a unit come in the order in which its orders became current, also when an order ends in its own start.
 */
public final class OrderStartedEvent extends PostEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<OrderStartedEvent> TYPE = EventType.post("orders.order-started", OrderStartedEvent.class,
                                                                                    OrderStartedEvent::new, OrderStartedEvent::copy);

    /**
     * Copies the values of a published event into a copy ({@link EventCopier}).
     */
    private static void copy(@NotNull OrderStartedEvent source, @NotNull OrderStartedEvent target) {
        target.set(source.getUnit(), source.getOrderType());
    }


    private @Nullable Unit unit;
    private @Nullable OrderType orderType;

    /**
     * Creates an {@link OrderStartedEvent} instance that is not filled.
     */
    private OrderStartedEvent() {
        this.unit      = null;
        this.orderType = null;
    }

    /**
     * @return the unit whose order starts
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
     * @return the type of the order that starts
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
     * Fills the event.
     *
     * @param unit      the unit whose order starts
     * @param orderType the type of the order that starts
     * @throws IllegalStateException if the event is not prepared or already published
     */
    public void set(@NotNull Unit unit, @NotNull OrderType orderType) {
        this.checkFilling();

        this.unit      = unit;
        this.orderType = orderType;
    }


    /**
     * @param other the object to compare with
     * @return {@code true} if the other object is an event of the same class with the same values, {@code false} otherwise
     */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof OrderStartedEvent event &&
               event.unit == this.unit &&
               event.orderType == this.orderType;
    }

    /**
     * @return the hash of the values
     */
    @Override
    public int hashCode() {
        return combineHash(Objects.hashCode(this.unit), this.orderType);
    }
}
