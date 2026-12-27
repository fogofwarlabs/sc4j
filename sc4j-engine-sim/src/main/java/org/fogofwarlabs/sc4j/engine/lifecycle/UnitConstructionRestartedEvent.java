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
 * Announces a complete unit that is under construction again ({@link UnitLifecycle#restartConstruction}), for example one that morphs into a
 * building: it is {@link org.fogofwarlabs.sc4j.engine.entity.UnitLifecycleState#UNDER_CONSTRUCTION} and no longer counts as completed nor
 * provides its capacity.
 */
public final class UnitConstructionRestartedEvent extends PostEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<UnitConstructionRestartedEvent> TYPE = EventType.post("lifecycle.construction-restarted",
                                                                                                 UnitConstructionRestartedEvent.class,
                                                                                                 UnitConstructionRestartedEvent::new,
                                                                                                 UnitConstructionRestartedEvent::copy);

    /**
     * Copies the values of a published event into a copy ({@link EventCopier}).
     */
    private static void copy(@NotNull UnitConstructionRestartedEvent source, @NotNull UnitConstructionRestartedEvent target) {
        target.set(source.getUnit());
    }


    private @Nullable Unit unit;

    /**
     * Creates a {@link UnitConstructionRestartedEvent} instance that is not filled.
     */
    private UnitConstructionRestartedEvent() {
        this.unit = null;
    }

    /**
     * @return the unit under construction again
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
     * @param unit the unit under construction again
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
        return other instanceof UnitConstructionRestartedEvent event && event.unit == this.unit;
    }

    /**
     * @return the hash of the values
     */
    @Override
    public int hashCode() {
        return Objects.hashCode(this.unit);
    }
}
