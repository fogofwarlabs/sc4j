package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.event.EventCopier;
import org.fogofwarlabs.sc4j.engine.event.EventType;
import org.fogofwarlabs.sc4j.engine.event.PostEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * Announces that a producer made the unit of its front queue entry and placed it in the game, after the entry left the queue.
 */
public final class UnitProducedEvent extends PostEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<UnitProducedEvent> TYPE = EventType.post("production.unit-produced", UnitProducedEvent.class,
                                                                                    UnitProducedEvent::new, UnitProducedEvent::copy);

    /**
     * Copies the values of a published event into a copy ({@link EventCopier}).
     */
    private static void copy(@NotNull UnitProducedEvent source, @NotNull UnitProducedEvent target) {
        target.set(source.getProducer(), source.getUnit());
    }


    private @Nullable Unit producer;
    private @Nullable Unit unit;

    /**
     * Creates a {@link UnitProducedEvent} instance that is not filled.
     */
    private UnitProducedEvent() {
        this.producer = null;
        this.unit     = null;
    }

    /**
     * @return the producing unit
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
     * @return the made unit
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
     * @param producer the producing unit
     * @param unit     the made unit
     * @throws IllegalStateException if the event is not open for filling
     */
    public void set(@NotNull Unit producer, @NotNull Unit unit) {
        this.checkFilling();

        this.producer = producer;
        this.unit     = unit;
    }


    /**
     * @param other the object to compare with
     * @return {@code true} if the other object is an event of the same class with the same values, {@code false} otherwise
     */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof UnitProducedEvent event && event.producer == this.producer && event.unit == this.unit;
    }

    /**
     * @return the hash of the values
     */
    @Override
    public int hashCode() {
        int hash = Objects.hashCode(this.producer);

        hash = combineHash(hash, this.unit);

        return hash;
    }
}
