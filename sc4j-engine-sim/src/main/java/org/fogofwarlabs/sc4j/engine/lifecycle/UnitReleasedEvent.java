package org.fogofwarlabs.sc4j.engine.lifecycle;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.event.EventCopier;
import org.fogofwarlabs.sc4j.engine.event.EventType;
import org.fogofwarlabs.sc4j.engine.event.PostEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * Announces a removed unit whose slot is freed ({@link UnitLifecycle#release}, or {@link UnitLifecycle#remove} without dying time), before
 * the slot is freed: the unit still has its owner, type and position.
 */
public final class UnitReleasedEvent extends PostEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<UnitReleasedEvent> TYPE = EventType.post("lifecycle.unit-released", UnitReleasedEvent.class,
                                                                                    UnitReleasedEvent::new, UnitReleasedEvent::copy);

    /**
     * Copies the values of a published event into a copy ({@link EventCopier}).
     */
    private static void copy(@NotNull UnitReleasedEvent source, @NotNull UnitReleasedEvent target) {
        target.set(source.getUnit());
    }


    private @Nullable Unit unit;

    /**
     * Creates a {@link UnitReleasedEvent} instance that is not filled.
     */
    private UnitReleasedEvent() {
        this.unit = null;
    }

    /**
     * @return the released unit, with its owner, type and position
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
     * Fills the event.
     *
     * @param unit the released unit
     * @throws IllegalStateException if the event is not open for filling
     */
    public void set(@NotNull Unit unit) {
        this.checkFilling();

        this.unit = unit;
    }


    /**
     * @param other the object to compare with
     * @return {@code true} if the other object is an event of the same class with the same values, {@code false} otherwise
     */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof UnitReleasedEvent event && event.unit == this.unit;
    }

    /**
     * @return the hash of the values
     */
    @Override
    public int hashCode() {
        return Objects.hashCode(this.unit);
    }
}
