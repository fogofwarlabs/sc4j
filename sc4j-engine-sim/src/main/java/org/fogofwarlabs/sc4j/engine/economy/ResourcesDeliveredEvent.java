package org.fogofwarlabs.sc4j.engine.economy;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.type.ResourceKind;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.event.EventCopier;
import org.fogofwarlabs.sc4j.engine.event.EventType;
import org.fogofwarlabs.sc4j.engine.event.PostEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * Announces a worker's delivery to a drop-off ({@link HarvestSystem#deliver}): the worker carries nothing and the amount it carried is added
 * to its owner's amount.
 */
public final class ResourcesDeliveredEvent extends PostEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<ResourcesDeliveredEvent> TYPE = EventType.post("harvest.resources-delivered",
                                                                                          ResourcesDeliveredEvent.class,
                                                                                          ResourcesDeliveredEvent::new,
                                                                                          ResourcesDeliveredEvent::copy);

    /**
     * Copies the values of a published event into a copy ({@link EventCopier}).
     */
    private static void copy(@NotNull ResourcesDeliveredEvent source, @NotNull ResourcesDeliveredEvent target) {
        target.set(source.getWorker(), source.getDropOff(), source.getResourceKind(), source.getAmount());
    }


    private @Nullable Unit worker;
    private @Nullable Unit dropOff;
    private @Nullable ResourceKind resourceKind;
    private int amount;

    /**
     * Creates a {@link ResourcesDeliveredEvent} instance that is not filled.
     */
    private ResourcesDeliveredEvent() {
        this.worker       = null;
        this.dropOff      = null;
        this.resourceKind = null;
        this.amount       = 0;
    }

    /**
     * @return the worker that delivered
     * @throws IllegalStateException if the event is not filled
     */
    public @NotNull Unit getWorker() {
        Unit filled = this.worker;

        if (filled == null) {
            throw Exceptions.newIllegalStateException("The event {0} is not filled.", TYPE);
        }

        return filled;
    }

    /**
     * @return the drop-off the worker delivered to
     * @throws IllegalStateException if the event is not filled
     */
    public @NotNull Unit getDropOff() {
        Unit filled = this.dropOff;

        if (filled == null) {
            throw Exceptions.newIllegalStateException("The event {0} is not filled.", TYPE);
        }

        return filled;
    }

    /**
     * @return the resource kind the worker delivered
     * @throws IllegalStateException if the event is not filled
     */
    public @NotNull ResourceKind getResourceKind() {
        ResourceKind filled = this.resourceKind;

        if (filled == null) {
            throw Exceptions.newIllegalStateException("The event {0} is not filled.", TYPE);
        }

        return filled;
    }

    /**
     * @return the amount the owner got
     */
    public int getAmount() {
        return this.amount;
    }


    /**
     * Fills the event.
     *
     * @param worker       the worker that delivered
     * @param dropOff      the drop-off the worker delivered to
     * @param resourceKind the resource kind the worker delivered
     * @param amount       the amount the owner got
     * @throws IllegalStateException if the event is not open for filling
     */
    public void set(@NotNull Unit worker, @NotNull Unit dropOff, @NotNull ResourceKind resourceKind, int amount) {
        this.checkFilling();

        this.worker       = worker;
        this.dropOff      = dropOff;
        this.resourceKind = resourceKind;
        this.amount       = amount;
    }


    /**
     * @param other the object to compare with
     * @return {@code true} if the other object is an event of the same class with the same values, {@code false} otherwise
     */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof ResourcesDeliveredEvent event &&
               event.worker == this.worker &&
               event.dropOff == this.dropOff &&
               event.resourceKind == this.resourceKind &&
               event.amount == this.amount;
    }

    /**
     * @return the hash of the values
     */
    @Override
    public int hashCode() {
        int hash = Objects.hashCode(this.worker);

        hash = combineHash(hash, this.dropOff);
        hash = combineHash(hash, this.resourceKind);
        hash = combineHash(hash, this.amount);

        return hash;
    }
}
