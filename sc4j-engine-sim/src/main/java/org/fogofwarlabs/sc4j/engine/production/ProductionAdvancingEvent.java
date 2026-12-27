package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.event.EventType;
import org.fogofwarlabs.sc4j.engine.event.PreEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Asks before the queue of a producer advances in a tick, also before its front entry starts. The production system fills the producer and the
 * ticks the front entry advances by; a listener changes the ticks ({@link #setAmount}) or holds the queue for the tick ({@link #setCancelled}). A
 * held queue does not start its front entry and keeps its remaining time.
 * <p>
 * Every enabled listener is called, also once one cancelled the event; a listener that does not act on a held queue checks {@link #isCancelled()}
 * first.
 */
public final class ProductionAdvancingEvent extends PreEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<ProductionAdvancingEvent> TYPE = EventType.pre("production.advancing", ProductionAdvancingEvent.class,
                                                                                          ProductionAdvancingEvent::new);

    private @Nullable Unit producer;

    private int amount;
    private boolean cancelled;

    /**
     * Creates a {@link ProductionAdvancingEvent} instance that is not filled.
     */
    private ProductionAdvancingEvent() {
        this.producer = null;

        this.amount    = 0;
        this.cancelled = false;
    }

    /**
     * @return the producing unit whose queue advances
     * @throws IllegalStateException if the event is not filled
     */
    public @NotNull Unit getProducer() {
        Unit filled = this.producer;

        if (filled == null) {
            throw Exceptions.newIllegalStateException("The event {0} is not filled.", TYPE);
        }

        return filled;
    }

    /**
     * @return the ticks the front entry advances by, {@code 0} or more
     */
    public int getAmount() {
        return this.amount;
    }

    /**
     * Sets the ticks the front entry advances by; a later listener may set them again.
     *
     * @param amount the ticks, {@code 0} or more
     * @throws IllegalArgumentException if the ticks are negative
     * @throws IllegalStateException    if no dispatch of the event runs
     */
    public void setAmount(int amount) {
        this.checkDispatching();

        if (amount < 0) {
            throw Exceptions.newIllegalArgumentException("Invalid advance of a production queue: {0}", amount);
        }

        this.amount = amount;
    }

    /**
     * @return {@code true} if a listener holds the queue for the tick, {@code false} otherwise
     */
    public boolean isCancelled() {
        return this.cancelled;
    }

    /**
     * Sets whether the queue is held for the tick; a later listener may set it again.
     *
     * @param cancelled whether the queue is held
     * @throws IllegalStateException if no dispatch of the event runs
     */
    public void setCancelled(boolean cancelled) {
        this.checkDispatching();

        this.cancelled = cancelled;
    }


    /**
     * Fills the event and clears the cancellation.
     *
     * @param producer the producing unit whose queue advances
     * @param amount   the ticks the front entry advances by without an answer
     * @throws IllegalStateException if the event is not open for filling
     */
    public void reset(@NotNull Unit producer, int amount) {
        this.checkFilling();

        this.producer = producer;

        this.amount    = amount;
        this.cancelled = false;
    }
}
