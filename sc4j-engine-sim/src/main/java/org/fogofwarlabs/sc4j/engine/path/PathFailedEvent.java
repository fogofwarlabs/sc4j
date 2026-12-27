package org.fogofwarlabs.sc4j.engine.path;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.event.EventCopier;
import org.fogofwarlabs.sc4j.engine.event.EventType;
import org.fogofwarlabs.sc4j.engine.event.PostEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * Tells that a path update found no path for a unit to its destination ({@link PathfindingSystem#updatePath}): the destination cannot be reached
 * from where the unit stands, and the unit holds no path. Positions are world units.
 */
public final class PathFailedEvent extends PostEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<PathFailedEvent> TYPE = EventType.post("pathfinding.path-failed", PathFailedEvent.class,
                                                                                  PathFailedEvent::new, PathFailedEvent::copy);

    /**
     * Copies the values of a published event into a copy ({@link EventCopier}).
     */
    private static void copy(@NotNull PathFailedEvent source, @NotNull PathFailedEvent target) {
        target.set(source.getUnit(), source.getDestinationX(), source.getDestinationY());
    }


    private @Nullable Unit unit;

    private int destinationX;
    private int destinationY;

    /**
     * Creates a {@link PathFailedEvent} instance that is not filled.
     */
    private PathFailedEvent() {
        this.unit = null;

        this.destinationX = 0;
        this.destinationY = 0;
    }

    /**
     * @return the unit without a path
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
     * @return the x coordinate of the destination the unit cannot reach
     */
    public int getDestinationX() {
        return this.destinationX;
    }

    /**
     * @return the y coordinate of the destination the unit cannot reach
     */
    public int getDestinationY() {
        return this.destinationY;
    }


    /**
     * Fills the event.
     *
     * @param unit         the unit without a path
     * @param destinationX the x coordinate of the destination
     * @param destinationY the y coordinate of the destination
     * @throws IllegalStateException if the event is not prepared or already published
     */
    public void set(@NotNull Unit unit, int destinationX, int destinationY) {
        this.checkFilling();

        this.unit = unit;

        this.destinationX = destinationX;
        this.destinationY = destinationY;
    }


    /**
     * @param other the object to compare with
     * @return {@code true} if the other object is an event of the same class with the same values, {@code false} otherwise
     */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof PathFailedEvent event &&
               event.unit == this.unit &&
               event.destinationX == this.destinationX &&
               event.destinationY == this.destinationY;
    }

    /**
     * @return the hash of the values
     */
    @Override
    public int hashCode() {
        int hash = Objects.hashCode(this.unit);

        hash = combineHash(hash, this.destinationX);
        hash = combineHash(hash, this.destinationY);

        return hash;
    }
}
