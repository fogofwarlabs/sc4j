package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.event.EventType;
import org.fogofwarlabs.sc4j.engine.event.PreEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Asks before the research of a producer advances in a tick. The research system fills the producer and the ticks its research advances by; a
 * listener changes the ticks ({@link #setAmount}) or holds the research for the tick ({@link #setCancelled}). A held research keeps its remaining
 * time.
 * <p>
 * Every enabled listener is called, also once one cancelled the event; a listener that does not act on a held research checks
 * {@link #isCancelled()} first.
 */
public final class ResearchAdvancingEvent extends PreEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<ResearchAdvancingEvent> TYPE = EventType.pre("research.advancing", ResearchAdvancingEvent.class,
                                                                                        ResearchAdvancingEvent::new);

    private @Nullable Unit producer;

    private int amount;
    private boolean cancelled;

    /**
     * Creates a {@link ResearchAdvancingEvent} instance that is not filled.
     */
    private ResearchAdvancingEvent() {
        this.producer = null;

        this.amount    = 0;
        this.cancelled = false;
    }

    /**
     * @return the producing unit whose research advances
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
     * @return the ticks the research advances by, {@code 0} or more
     */
    public int getAmount() {
        return this.amount;
    }

    /**
     * Sets the ticks the research advances by; a later listener may set them again.
     *
     * @param amount the ticks, {@code 0} or more
     * @throws IllegalArgumentException if the ticks are negative
     * @throws IllegalStateException    if no dispatch of the event runs
     */
    public void setAmount(int amount) {
        this.checkDispatching();

        if (amount < 0) {
            throw Exceptions.newIllegalArgumentException("Invalid advance of a research: {0}", amount);
        }

        this.amount = amount;
    }

    /**
     * @return {@code true} if a listener holds the research for the tick, {@code false} otherwise
     */
    public boolean isCancelled() {
        return this.cancelled;
    }

    /**
     * Sets whether the research is held for the tick; a later listener may set it again.
     *
     * @param cancelled whether the research is held
     * @throws IllegalStateException if no dispatch of the event runs
     */
    public void setCancelled(boolean cancelled) {
        this.checkDispatching();

        this.cancelled = cancelled;
    }


    /**
     * Fills the event and clears the cancellation.
     *
     * @param producer the producing unit whose research advances
     * @param amount   the ticks the research advances by without an answer
     * @throws IllegalStateException if the event is not open for filling
     */
    public void reset(@NotNull Unit producer, int amount) {
        this.checkFilling();

        this.producer = producer;

        this.amount    = amount;
        this.cancelled = false;
    }
}
