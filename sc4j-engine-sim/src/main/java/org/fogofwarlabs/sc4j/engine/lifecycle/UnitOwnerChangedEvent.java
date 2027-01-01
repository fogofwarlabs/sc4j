package org.fogofwarlabs.sc4j.engine.lifecycle;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.event.EventCopier;
import org.fogofwarlabs.sc4j.engine.event.EventType;
import org.fogofwarlabs.sc4j.engine.event.PostEvent;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * Announces a unit with a new owner ({@link UnitLifecycle#transfer}): a player of the game, or none ({@link Unit#findOwner()} is {@code null}) for
 * an owner the game has no player for.
 */
public final class UnitOwnerChangedEvent extends PostEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<UnitOwnerChangedEvent> TYPE = EventType.post("lifecycle.owner-changed", UnitOwnerChangedEvent.class,
                                                                                        UnitOwnerChangedEvent::new, UnitOwnerChangedEvent::copy);

    /**
     * Copies the values of a published event into a copy ({@link EventCopier}).
     */
    private static void copy(@NotNull UnitOwnerChangedEvent source, @NotNull UnitOwnerChangedEvent target) {
        target.set(source.getUnit(), source.findPreviousOwner());
    }


    private @Nullable Unit unit;
    private @Nullable Player previousOwner;

    /**
     * Creates a {@link UnitOwnerChangedEvent} instance that is not filled.
     */
    private UnitOwnerChangedEvent() {
        this.unit          = null;
        this.previousOwner = null;
    }

    /**
     * @return the unit with its new owner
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
     * @return the owner the unit had before, or {@code null} if no player owned it
     */
    public @Nullable Player findPreviousOwner() {
        return this.previousOwner;
    }


    /**
     * Fills the event.
     *
     * @param unit          the unit with its new owner
     * @param previousOwner the owner the unit had before, or {@code null} if no player owned it
     * @throws IllegalStateException if the event is not open for filling
     */
    public void set(@NotNull Unit unit, @Nullable Player previousOwner) {
        this.checkFilling();

        this.unit          = unit;
        this.previousOwner = previousOwner;
    }


    /**
     * @param other the object to compare with
     * @return {@code true} if the other object is an event of the same class with the same values, {@code false} otherwise
     */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof UnitOwnerChangedEvent event && event.unit == this.unit && event.previousOwner == this.previousOwner;
    }

    /**
     * @return the hash of the values
     */
    @Override
    public int hashCode() {
        int hash = Objects.hashCode(this.unit);

        hash = combineHash(hash, this.previousOwner);

        return hash;
    }
}
