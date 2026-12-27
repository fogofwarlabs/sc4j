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
 * Tells that a unit left the map into a container, or without one ({@link UnitLifecycle#enterContainer}). The unit is off the map
 * ({@link Unit#isInWorld()}) and inside the container ({@link Unit#findContainer()}).
 */
public final class UnitEnteredContainerEvent extends PostEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<UnitEnteredContainerEvent> TYPE = EventType.post("lifecycle.unit-entered-container",
                                                                                            UnitEnteredContainerEvent.class,
                                                                                            UnitEnteredContainerEvent::new,
                                                                                            UnitEnteredContainerEvent::copy);

    /**
     * Copies the values of a published event into a copy ({@link EventCopier}).
     */
    private static void copy(@NotNull UnitEnteredContainerEvent source, @NotNull UnitEnteredContainerEvent target) {
        target.set(source.getUnit(), source.findContainer());
    }


    private @Nullable Unit unit;
    private @Nullable Unit container;

    private UnitEnteredContainerEvent() {
        this.unit      = null;
        this.container = null;
    }

    /**
     * @return the unit that left the map
     * @throws IllegalStateException if the event was never filled
     */
    public @NotNull Unit getUnit() {
        Unit filled = this.unit;

        if (filled == null) {
            throw Exceptions.newIllegalStateException("The event {0} holds no unit.", TYPE);
        }

        return filled;
    }

    /**
     * @return the container the unit entered, or {@code null} if it left the map without one
     */
    public @Nullable Unit findContainer() {
        return this.container;
    }

    /**
     * Fills the event.
     *
     * @param unit      the unit that left the map
     * @param container the container the unit entered, or {@code null} for none
     * @throws IllegalStateException if the event is not prepared or already published
     */
    public void set(@NotNull Unit unit, @Nullable Unit container) {
        this.checkFilling();

        this.unit      = unit;
        this.container = container;
    }


    /**
     * @param other the object to compare with
     * @return {@code true} if the other object is an event of the same class with the same values, {@code false} otherwise
     */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof UnitEnteredContainerEvent event && event.unit == this.unit && event.container == this.container;
    }

    /**
     * @return the hash of the values
     */
    @Override
    public int hashCode() {
        int hash = Objects.hashCode(this.unit);

        hash = combineHash(hash, this.container);

        return hash;
    }
}
