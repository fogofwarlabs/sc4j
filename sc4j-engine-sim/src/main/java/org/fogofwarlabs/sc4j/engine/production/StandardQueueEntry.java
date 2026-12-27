package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.order.OrderTarget;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Names one entry of a producer's queue in the unit columns of the {@link StandardProductionSystem} by its stamp: the entry stays the same entry
 * while it is in the queue, whatever slot it moves to, and two reads of one entry are equal. Only the production system creates entries; readers
 * get them as {@link QueueEntry}s ({@link StandardProductionSystem#getQueueEntries}).
 */
final class StandardQueueEntry implements QueueEntry {
    private static final int HASH_MULTIPLIER = 31;

    private final @NotNull StandardProductionSystem production;

    private final @NotNull Unit producer;
    private final int stamp;

    /**
     * Creates a {@link StandardQueueEntry} instance for one entry of a producer's queue.
     *
     * @param production the production system whose columns hold the queue
     * @param producer   the producing unit
     * @param stamp      the stamp of the entry
     */
    StandardQueueEntry(@NotNull StandardProductionSystem production, @NotNull Unit producer, int stamp) {
        this.production = production;

        this.producer = producer;
        this.stamp    = stamp;
    }

    /**
     * @return the producing unit whose queue holds the entry
     */
    @Override
    public @NotNull Unit getProducer() {
        return this.producer;
    }

    /**
     * @return the queue slot the entry is in now, {@code 0} for the entry in progress
     * @throws IllegalStateException if the entry is no longer in the producer's queue
     */
    @Override
    public int getSlot() {
        int slot = this.production.findSlot(this.producer, this.stamp);

        if (slot < 0) {
            throw Exceptions.newIllegalStateException("The queue entry {0} is no longer in the queue.", this);
        }

        return slot;
    }

    /**
     * @return the unit type the entry makes
     * @throws IllegalStateException if the entry is no longer in the producer's queue
     */
    @Override
    public @NotNull UnitType getType() {
        return this.production.getQueuedType(this.producer, this.getSlot());
    }

    /**
     * @return what the entry is aimed at, {@link OrderTarget#NONE} if nothing
     * @throws IllegalStateException if the entry is no longer in the producer's queue
     */
    @Override
    public @NotNull OrderTarget getTarget() {
        return this.production.getQueuedTarget(this.producer, this.getSlot());
    }

    /**
     * Checks whether the entry is one of a production system's.
     *
     * @param system the production system
     * @return {@code true} if the system created the entry, {@code false} otherwise
     */
    boolean isOf(@NotNull StandardProductionSystem system) {
        return this.production == system;
    }

    /**
     * @return the stamp that tells the entry from every other entry of the producer
     */
    int getStamp() {
        return this.stamp;
    }


    /**
     * @param other the object to compare with
     * @return {@code true} if the other object is an entry of the same production system, producer and stamp, {@code false} otherwise
     */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof StandardQueueEntry entry && entry.production == this.production && entry.producer == this.producer &&
               entry.stamp == this.stamp;
    }

    /**
     * @return the hash of the producer and the stamp
     */
    @Override
    public int hashCode() {
        return HASH_MULTIPLIER * this.producer.hashCode() + this.stamp;
    }

    /**
     * @return the producer and the stamp, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        return "(unit " + this.producer.getIndex() + ", entry " + this.stamp + ")";
    }
}
