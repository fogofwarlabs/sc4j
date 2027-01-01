package org.fogofwarlabs.sc4j.engine.status;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.type.StatusType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.event.EventCopier;
import org.fogofwarlabs.sc4j.engine.event.EventType;
import org.fogofwarlabs.sc4j.engine.event.PostEvent;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * Announces a status applied to a unit ({@link StatusSystem#apply}), after every apply: with the strength, time and source of the apply and the
 * strength and remaining time the status had before. The status system holds the values that result ({@link StatusSystem#getStrength},
 * {@link StatusSystem#getRemainingTime}); a listener changes them with {@link StatusSystem#setStrength} and {@link StatusSystem#setRemainingTime}.
 */
public final class StatusAppliedEvent extends PostEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<StatusAppliedEvent> TYPE = EventType.post("statuses.status-applied", StatusAppliedEvent.class,
                                                                                     StatusAppliedEvent::new, StatusAppliedEvent::copy);

    /**
     * Copies the values of a published event into a copy ({@link EventCopier}).
     */
    private static void copy(@NotNull StatusAppliedEvent source, @NotNull StatusAppliedEvent target) {
        target.set(source.getUnit(),
                   source.getStatus(),
                   source.getStrength(),
                   source.getTime(),
                   source.findSource(),
                   source.getPreviousStrength(),
                   source.getPreviousRemainingTime());
    }


    private @Nullable Unit unit;
    private @Nullable StatusType status;
    private int strength;
    private int time;
    private @Nullable Player source;

    private int previousStrength;
    private int previousRemainingTime;

    /**
     * Creates a {@link StatusAppliedEvent} instance that is not filled.
     */
    private StatusAppliedEvent() {
        this.unit     = null;
        this.status   = null;
        this.strength = 0;
        this.time     = 0;
        this.source   = null;

        this.previousStrength      = 0;
        this.previousRemainingTime = 0;
    }

    /**
     * @return the unit the status is applied to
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
     * @return the status kind
     * @throws IllegalStateException if the event is not filled
     */
    public @NotNull StatusType getStatus() {
        StatusType filled = this.status;

        if (filled == null) {
            throw Exceptions.newIllegalStateException("The event {0} is not filled.", TYPE);
        }

        return filled;
    }

    /**
     * @return the strength the apply gave
     */
    public int getStrength() {
        return this.strength;
    }

    /**
     * @return the ticks the apply gave
     */
    public int getTime() {
        return this.time;
    }

    /**
     * @return the player that applied the status, or {@code null} for none
     */
    public @Nullable Player findSource() {
        return this.source;
    }

    /**
     * @return the strength the status had before the apply, {@code 0} if it was not active
     */
    public int getPreviousStrength() {
        return this.previousStrength;
    }

    /**
     * @return the remaining time the status had before the apply, {@code 0} if it was not active
     */
    public int getPreviousRemainingTime() {
        return this.previousRemainingTime;
    }


    /**
     * Fills the event.
     *
     * @param unit                  the unit the status is applied to
     * @param status                the status kind
     * @param strength              the strength the apply gave
     * @param time                  the ticks the apply gave
     * @param source                the player that applied the status, or {@code null} for none
     * @param previousStrength      the strength the status had before the apply, {@code 0} if it was not active
     * @param previousRemainingTime the remaining time the status had before the apply, {@code 0} if it was not active
     * @throws IllegalStateException if the event is not open for filling
     */
    public void set(@NotNull Unit unit, @NotNull StatusType status, int strength, int time, @Nullable Player source,
                    int previousStrength, int previousRemainingTime) {
        this.checkFilling();

        this.unit     = unit;
        this.status   = status;
        this.strength = strength;
        this.time     = time;
        this.source   = source;

        this.previousStrength      = previousStrength;
        this.previousRemainingTime = previousRemainingTime;
    }


    /**
     * @param other the object to compare with
     * @return {@code true} if the other object is an event of the same class with the same values, {@code false} otherwise
     */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof StatusAppliedEvent event &&
               event.unit == this.unit &&
               event.status == this.status &&
               event.strength == this.strength &&
               event.time == this.time &&
               event.source == this.source &&
               event.previousStrength == this.previousStrength &&
               event.previousRemainingTime == this.previousRemainingTime;
    }

    /**
     * @return the hash of the values
     */
    @Override
    public int hashCode() {
        int hash = Objects.hashCode(this.unit);

        hash = combineHash(hash, this.status);
        hash = combineHash(hash, this.strength);
        hash = combineHash(hash, this.time);
        hash = combineHash(hash, this.source);
        hash = combineHash(hash, this.previousStrength);
        hash = combineHash(hash, this.previousRemainingTime);

        return hash;
    }
}
