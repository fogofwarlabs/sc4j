package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.event.EventType;
import org.fogofwarlabs.sc4j.engine.event.PreEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Asks before the construction of a building advances in a tick. The construction system fills the building and the ticks its construction
 * advances by; a listener changes the ticks ({@link #setAmount}) or holds the construction for the tick ({@link #setCancelled}). A held
 * construction keeps its remaining time and hit points.
 * <p>
 * Every enabled listener is called, also once one cancelled the event; a listener that does not act on a held construction checks
 * {@link #isCancelled()} first.
 */
public final class ConstructionAdvancingEvent extends PreEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<ConstructionAdvancingEvent> TYPE = EventType.pre("construction.advancing",
                                                                                            ConstructionAdvancingEvent.class,
                                                                                            ConstructionAdvancingEvent::new);

    private @Nullable Unit building;

    private int amount;
    private boolean cancelled;

    /**
     * Creates a {@link ConstructionAdvancingEvent} instance that is not filled.
     */
    private ConstructionAdvancingEvent() {
        this.building = null;

        this.amount    = 0;
        this.cancelled = false;
    }

    /**
     * @return the building under construction
     * @throws IllegalStateException if the event is not filled
     */
    public @NotNull Unit getBuilding() {
        Unit filled = this.building;

        if (filled == null) {
            throw Exceptions.newIllegalStateException("The event {0} is not filled.", TYPE);
        }

        return filled;
    }

    /**
     * @return the ticks the construction advances by, {@code 0} or more
     */
    public int getAmount() {
        return this.amount;
    }

    /**
     * Sets the ticks the construction advances by; a later listener may set them again.
     *
     * @param amount the ticks, {@code 0} or more
     * @throws IllegalArgumentException if the ticks are negative
     * @throws IllegalStateException    if no dispatch of the event runs
     */
    public void setAmount(int amount) {
        this.checkDispatching();

        if (amount < 0) {
            throw Exceptions.newIllegalArgumentException("Invalid advance of a construction: {0}", amount);
        }

        this.amount = amount;
    }

    /**
     * @return {@code true} if a listener holds the construction for the tick, {@code false} otherwise
     */
    public boolean isCancelled() {
        return this.cancelled;
    }

    /**
     * Sets whether the construction is held for the tick; a later listener may set it again.
     *
     * @param cancelled whether the construction is held
     * @throws IllegalStateException if no dispatch of the event runs
     */
    public void setCancelled(boolean cancelled) {
        this.checkDispatching();

        this.cancelled = cancelled;
    }


    /**
     * Fills the event and clears the cancellation.
     *
     * @param building the building under construction
     * @param amount   the ticks the construction advances by without an answer
     * @throws IllegalStateException if the event is not open for filling
     */
    public void reset(@NotNull Unit building, int amount) {
        this.checkFilling();

        this.building = building;

        this.amount    = amount;
        this.cancelled = false;
    }
}
