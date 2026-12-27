package org.fogofwarlabs.sc4j.engine.order;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.action.ActionRequest;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.event.EventType;
import org.fogofwarlabs.sc4j.engine.event.PreEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Asks before an issued order is given ({@link OrderSystem#issue(ActionRequest, Unit, OrderType, OrderTarget, boolean)}), once the order system's
 * validator allowed it. A listener changes the order type ({@link #setOrderType}), the target ({@link #setTarget}) and whether the order is queued
 * ({@link #setQueued}), or refuses the order with a reason ({@link #setRefusal}). The order system gives the order as the listeners left it,
 * without checking it again; a refused order is not given, and {@link OrderRefusedEvent} announces it.
 * <p>
 * A preview ({@link ActionRequest#isPreview()}) does not publish the event, and neither does an order a game's rules assign
 * ({@link OrderSystem#assignOrder(Unit, OrderType, OrderTarget, boolean)}). Every enabled listener is called, also once one refused the order; a
 * listener that does not act on a refused order checks {@link #isCancelled()} first.
 */
public final class OrderIssuingEvent extends PreEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<OrderIssuingEvent> TYPE = EventType.pre("orders.order-issuing", OrderIssuingEvent.class,
                                                                                   OrderIssuingEvent::new);

    private @Nullable ActionRequest request;
    private @Nullable Unit unit;

    private @Nullable OrderType orderType;
    private final @NotNull MutableOrderTarget target;
    private boolean queued;

    private @Nullable ActionVerdict refusal;

    /**
     * Creates an {@link OrderIssuingEvent} instance that is not filled.
     */
    private OrderIssuingEvent() {
        this.request = null;
        this.unit    = null;

        this.orderType = null;
        this.target    = new MutableOrderTarget();
        this.queued    = false;

        this.refusal = null;
    }

    /**
     * @return the request of the order
     * @throws IllegalStateException if the event is not filled
     */
    public @NotNull ActionRequest getRequest() {
        ActionRequest filled = this.request;

        if (filled == null) {
            throw Exceptions.newIllegalStateException("The event {0} is not filled.", TYPE);
        }

        return filled;
    }

    /**
     * @return the unit that takes the order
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
     * @return the order type the unit takes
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
     * Sets the order type the unit takes.
     *
     * @param orderType the order type
     * @throws IllegalStateException if no dispatch of the event runs
     */
    public void setOrderType(@NotNull OrderType orderType) {
        this.checkDispatching();

        this.orderType = orderType;
    }

    /**
     * Returns what the order is aimed at, with its operand. Listeners read it only; {@link #setTarget} changes it.
     *
     * @return the target of the order
     */
    public @NotNull OrderTarget getTarget() {
        return this.target;
    }

    /**
     * Sets what the order is aimed at, with its operand; the event keeps a copy.
     *
     * @param target the target of the order
     * @throws IllegalStateException if no dispatch of the event runs
     */
    public void setTarget(@NotNull OrderTarget target) {
        this.checkDispatching();

        this.target.set(target);
    }

    /**
     * @return {@code true} if the order is appended after the unit's orders, {@code false} if it replaces them
     */
    public boolean isQueued() {
        return this.queued;
    }

    /**
     * Sets whether the order is appended after the unit's orders instead of replacing them.
     *
     * @param queued whether the order is queued
     * @throws IllegalStateException if no dispatch of the event runs
     */
    public void setQueued(boolean queued) {
        this.checkDispatching();

        this.queued = queued;
    }

    /**
     * @return {@code true} if a listener refused the order, so it is not given, {@code false} otherwise
     */
    public boolean isCancelled() {
        return this.refusal != null;
    }

    /**
     * @return why the order is refused, or {@code null} if it is given
     */
    public @Nullable ActionVerdict findRefusal() {
        return this.refusal;
    }

    /**
     * Sets why the order is refused; a later listener may set it again or clear it.
     *
     * @param refusal why the order is refused, or {@code null} to give the order
     * @throws IllegalArgumentException if the verdict allows the order
     * @throws IllegalStateException    if no dispatch of the event runs
     */
    public void setRefusal(@Nullable ActionVerdict refusal) {
        this.checkDispatching();

        if (refusal != null && refusal.isAllowed()) {
            throw Exceptions.newIllegalArgumentException("The verdict {0} refuses nothing.", refusal);
        }

        this.refusal = refusal;
    }


    /**
     * Fills the event and clears the refusal.
     *
     * @param request   the request of the order
     * @param unit      the unit that takes the order
     * @param orderType the order type
     * @param target    what the order is aimed at, with its operand; the event keeps a copy
     * @param queued    whether the order is appended after the unit's orders instead of replacing them
     * @throws IllegalStateException if the event is not open for filling
     */
    public void reset(@NotNull ActionRequest request, @NotNull Unit unit, @NotNull OrderType orderType, @NotNull OrderTarget target,
                      boolean queued) {
        this.checkFilling();

        this.request = request;
        this.unit    = unit;

        this.orderType = orderType;
        this.queued    = queued;

        this.target.set(target);

        this.refusal = null;
    }
}
