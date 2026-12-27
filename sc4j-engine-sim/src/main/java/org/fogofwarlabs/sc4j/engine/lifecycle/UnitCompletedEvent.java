package org.fogofwarlabs.sc4j.engine.lifecycle;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.UnitLifecycleState;
import org.fogofwarlabs.sc4j.engine.event.EventCopier;
import org.fogofwarlabs.sc4j.engine.event.EventType;
import org.fogofwarlabs.sc4j.engine.event.PostEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * Announces a completed unit ({@link UnitLifecycle#complete}): it is {@link UnitLifecycleState#COMPLETE}. The previous state tells a spawned unit
 * ({@link UnitLifecycleState#SPAWNED}) from a building whose construction completed ({@link UnitLifecycleState#UNDER_CONSTRUCTION}).
 */
public final class UnitCompletedEvent extends PostEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<UnitCompletedEvent> TYPE = EventType.post("lifecycle.unit-completed", UnitCompletedEvent.class,
                                                                                     UnitCompletedEvent::new, UnitCompletedEvent::copy);

    /**
     * Copies the values of a published event into a copy ({@link EventCopier}).
     */
    private static void copy(@NotNull UnitCompletedEvent source, @NotNull UnitCompletedEvent target) {
        target.set(source.getUnit(), source.getPreviousState());
    }


    private @Nullable Unit unit;
    private @Nullable UnitLifecycleState previousState;

    /**
     * Creates a {@link UnitCompletedEvent} instance that is not filled.
     */
    private UnitCompletedEvent() {
        this.unit          = null;
        this.previousState = null;
    }

    /**
     * @return the completed unit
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
     * @return the state of the unit before it completed: {@link UnitLifecycleState#SPAWNED} or {@link UnitLifecycleState#UNDER_CONSTRUCTION}
     * @throws IllegalStateException if the event is not filled
     */
    public @NotNull UnitLifecycleState getPreviousState() {
        UnitLifecycleState filled = this.previousState;

        if (filled == null) {
            throw Exceptions.newIllegalStateException("The event {0} is not filled.", TYPE);
        }

        return filled;
    }


    /**
     * Fills the event.
     *
     * @param unit          the completed unit
     * @param previousState the state of the unit before it completed
     * @throws IllegalStateException if the event is not open for filling
     */
    public void set(@NotNull Unit unit, @NotNull UnitLifecycleState previousState) {
        this.checkFilling();

        this.unit          = unit;
        this.previousState = previousState;
    }


    /**
     * @param other the object to compare with
     * @return {@code true} if the other object is an event of the same class with the same values, {@code false} otherwise
     */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof UnitCompletedEvent event && event.unit == this.unit && event.previousState == this.previousState;
    }

    /**
     * @return the hash of the values
     */
    @Override
    public int hashCode() {
        return combineHash(Objects.hashCode(this.unit), this.previousState);
    }
}
