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
 * Announces that a queue entry of a producer moved from one slot to another: to an earlier slot after a cancel or a produced entry, or by a
 * move ({@link ProductionSystem#moveQueueEntry}).
 */
public final class QueueEntryMovedEvent extends PostEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<QueueEntryMovedEvent> TYPE = EventType.post("production.entry-moved", QueueEntryMovedEvent.class,
                                                                                       QueueEntryMovedEvent::new, QueueEntryMovedEvent::copy);

    /**
     * Copies the values of a published event into a copy ({@link EventCopier}).
     */
    private static void copy(@NotNull QueueEntryMovedEvent source, @NotNull QueueEntryMovedEvent target) {
        target.set(source.getProducer(), source.getSlot(), source.getSourceSlot());
    }


    private @Nullable Unit producer;
    private int slot;
    private int sourceSlot;

    /**
     * Creates a {@link QueueEntryMovedEvent} instance that is not filled.
     */
    private QueueEntryMovedEvent() {
        this.producer   = null;
        this.slot       = 0;
        this.sourceSlot = 0;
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
     * @return the slot that received the entry
     */
    public int getSlot() {
        return this.slot;
    }

    /**
     * @return the slot the entry left
     */
    public int getSourceSlot() {
        return this.sourceSlot;
    }


    /**
     * Fills the event.
     *
     * @param producer   the producing unit
     * @param slot       the slot that received the entry
     * @param sourceSlot the slot the entry left
     * @throws IllegalStateException if the event is not open for filling
     */
    public void set(@NotNull Unit producer, int slot, int sourceSlot) {
        this.checkFilling();

        this.producer   = producer;
        this.slot       = slot;
        this.sourceSlot = sourceSlot;
    }


    /**
     * @param other the object to compare with
     * @return {@code true} if the other object is an event of the same class with the same values, {@code false} otherwise
     */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof QueueEntryMovedEvent event &&
               event.producer == this.producer &&
               event.slot == this.slot &&
               event.sourceSlot == this.sourceSlot;
    }

    /**
     * @return the hash of the values
     */
    @Override
    public int hashCode() {
        int hash = Objects.hashCode(this.producer);

        hash = combineHash(hash, this.slot);
        hash = combineHash(hash, this.sourceSlot);

        return hash;
    }
}
