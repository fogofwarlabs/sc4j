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
 * Announces the end of a worker's gathering trip ({@link HarvestSystem#gather}): the worker took an amount from a container and carries it.
 * The container still is in the game; one that holds nothing then leaves it.
 */
public final class ResourcesGatheredEvent extends PostEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<ResourcesGatheredEvent> TYPE = EventType.post("harvest.resources-gathered",
                                                                                         ResourcesGatheredEvent.class,
                                                                                         ResourcesGatheredEvent::new, ResourcesGatheredEvent::copy);

    /**
     * Copies the values of a published event into a copy ({@link EventCopier}).
     */
    private static void copy(@NotNull ResourcesGatheredEvent source, @NotNull ResourcesGatheredEvent target) {
        target.set(source.getWorker(), source.getContainer(), source.getResourceKind(), source.getAmount());
    }


    private @Nullable Unit worker;
    private @Nullable Unit container;
    private @Nullable ResourceKind resourceKind;
    private int amount;

    /**
     * Creates a {@link ResourcesGatheredEvent} instance that is not filled.
     */
    private ResourcesGatheredEvent() {
        this.worker       = null;
        this.container    = null;
        this.resourceKind = null;
        this.amount       = 0;
    }

    /**
     * @return the worker that gathered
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
     * @return the container the worker gathered from
     * @throws IllegalStateException if the event is not filled
     */
    public @NotNull Unit getContainer() {
        Unit filled = this.container;

        if (filled == null) {
            throw Exceptions.newIllegalStateException("The event {0} is not filled.", TYPE);
        }

        return filled;
    }

    /**
     * @return the resource kind the worker carries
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
     * @return the amount the worker took from the container
     */
    public int getAmount() {
        return this.amount;
    }


    /**
     * Fills the event.
     *
     * @param worker       the worker that gathered
     * @param container    the container the worker gathered from
     * @param resourceKind the resource kind the worker carries
     * @param amount       the amount the worker took from the container
     * @throws IllegalStateException if the event is not open for filling
     */
    public void set(@NotNull Unit worker, @NotNull Unit container, @NotNull ResourceKind resourceKind, int amount) {
        this.checkFilling();

        this.worker       = worker;
        this.container    = container;
        this.resourceKind = resourceKind;
        this.amount       = amount;
    }


    /**
     * @param other the object to compare with
     * @return {@code true} if the other object is an event of the same class with the same values, {@code false} otherwise
     */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof ResourcesGatheredEvent event &&
               event.worker == this.worker &&
               event.container == this.container &&
               event.resourceKind == this.resourceKind &&
               event.amount == this.amount;
    }

    /**
     * @return the hash of the values
     */
    @Override
    public int hashCode() {
        int hash = Objects.hashCode(this.worker);

        hash = combineHash(hash, this.container);
        hash = combineHash(hash, this.resourceKind);
        hash = combineHash(hash, this.amount);

        return hash;
    }
}
