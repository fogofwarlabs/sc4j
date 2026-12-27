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
 * Announces that an entry was added to the queue of a producer, after its cost was spent.
 */
public final class QueueEntryAddedEvent extends PostEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<QueueEntryAddedEvent> TYPE = EventType.post("production.entry-added", QueueEntryAddedEvent.class,
                                                                                       QueueEntryAddedEvent::new, QueueEntryAddedEvent::copy);

    /**
     * Copies the values of a published event into a copy ({@link EventCopier}).
     */
    private static void copy(@NotNull QueueEntryAddedEvent source, @NotNull QueueEntryAddedEvent target) {
        target.set(source.getProducer(), source.getSlot());
    }


    private @Nullable Unit producer;
    private int slot;

    /**
     * Creates a {@link QueueEntryAddedEvent} instance that is not filled.
     */
    private QueueEntryAddedEvent() {
        this.producer = null;
        this.slot     = 0;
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
     * @return the slot of the added entry
     */
    public int getSlot() {
        return this.slot;
    }


    /**
     * Fills the event.
     *
     * @param producer the producing unit
     * @param slot     the slot of the added entry
     * @throws IllegalStateException if the event is not open for filling
     */
    public void set(@NotNull Unit producer, int slot) {
        this.checkFilling();

        this.producer = producer;
        this.slot     = slot;
    }


    /**
     * @param other the object to compare with
     * @return {@code true} if the other object is an event of the same class with the same values, {@code false} otherwise
     */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof QueueEntryAddedEvent event && event.producer == this.producer && event.slot == this.slot;
    }

    /**
     * @return the hash of the values
     */
    @Override
    public int hashCode() {
        int hash = Objects.hashCode(this.producer);

        hash = combineHash(hash, this.slot);

        return hash;
    }
}
