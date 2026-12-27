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
 * Announces a spawned unit ({@link UnitLifecycle#spawn}, {@link UnitLifecycle#announceSpawn}): it has its owner, type and position and is
 * {@link org.fogofwarlabs.sc4j.engine.entity.UnitLifecycleState#SPAWNED}; its pool columns hold their reset values.
 */
public final class UnitSpawnedEvent extends PostEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<UnitSpawnedEvent> TYPE = EventType.post("lifecycle.unit-spawned", UnitSpawnedEvent.class,
                                                                                   UnitSpawnedEvent::new, UnitSpawnedEvent::copy);

    /**
     * Copies the values of a published event into a copy ({@link EventCopier}).
     */
    private static void copy(@NotNull UnitSpawnedEvent source, @NotNull UnitSpawnedEvent target) {
        target.set(source.getUnit());
    }


    private @Nullable Unit unit;

    /**
     * Creates a {@link UnitSpawnedEvent} instance that is not filled.
     */
    private UnitSpawnedEvent() {
        this.unit = null;
    }

    /**
     * @return the spawned unit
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
     * @param unit the spawned unit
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
        return other instanceof UnitSpawnedEvent event && event.unit == this.unit;
    }

    /**
     * @return the hash of the values
     */
    @Override
    public int hashCode() {
        return Objects.hashCode(this.unit);
    }
}
