package org.fogofwarlabs.sc4j.engine.status;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.type.StatusType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.event.EventCopier;
import org.fogofwarlabs.sc4j.engine.event.EventType;
import org.fogofwarlabs.sc4j.engine.event.PostEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * Announces the end of a status of a unit: its time ran out, it was removed ({@link StatusSystem#remove}) or its time was set to {@code 0}
 * ({@link StatusSystem#setRemainingTime}). The status is no longer active.
 */
public final class StatusEndedEvent extends PostEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<StatusEndedEvent> TYPE = EventType.post("statuses.status-ended", StatusEndedEvent.class,
                                                                                   StatusEndedEvent::new, StatusEndedEvent::copy);

    /**
     * Copies the values of a published event into a copy ({@link EventCopier}).
     */
    private static void copy(@NotNull StatusEndedEvent source, @NotNull StatusEndedEvent target) {
        target.set(source.getUnit(), source.getStatus());
    }


    private @Nullable Unit unit;
    private @Nullable StatusType status;

    /**
     * Creates a {@link StatusEndedEvent} instance that is not filled.
     */
    private StatusEndedEvent() {
        this.unit   = null;
        this.status = null;
    }

    /**
     * @return the unit that held the status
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
     * @return the status kind
     * @throws IllegalStateException if the event is not filled
     */
    public @NotNull StatusType getStatus() {
        StatusType filled = this.status;

        if (filled == null) {
            throw Exceptions.newIllegalStateException("The event {0} is not filled.", TYPE);
        }

        return filled;
    }


    /**
     * Fills the event.
     *
     * @param unit   the unit that held the status
     * @param status the status kind
     * @throws IllegalStateException if the event is not open for filling
     */
    public void set(@NotNull Unit unit, @NotNull StatusType status) {
        this.checkFilling();

        this.unit   = unit;
        this.status = status;
    }


    /**
     * @param other the object to compare with
     * @return {@code true} if the other object is an event of the same class with the same values, {@code false} otherwise
     */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof StatusEndedEvent event && event.unit == this.unit && event.status == this.status;
    }

    /**
     * @return the hash of the values
     */
    @Override
    public int hashCode() {
        int hash = Objects.hashCode(this.unit);

        hash = combineHash(hash, this.status);

        return hash;
    }
}
