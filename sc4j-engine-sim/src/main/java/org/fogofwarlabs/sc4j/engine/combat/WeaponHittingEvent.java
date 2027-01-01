package org.fogofwarlabs.sc4j.engine.combat;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.type.WeaponType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.event.EventType;
import org.fogofwarlabs.sc4j.engine.event.PreEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Asks before a weapon hit on a target unit deals its damage. A cancelled hit misses ({@link #setCancelled}): neither the target nor any unit
 * around it takes damage. For example a shot from low ground at a unit on high ground misses by chance. A listener may change its own state and
 * draw random values from the game's random generator.
 * <p>
 * Every enabled listener is called, also once one cancelled the event; a later listener may set the cancellation again.
 */
public final class WeaponHittingEvent extends PreEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<WeaponHittingEvent> TYPE = EventType.pre("combat.weapon-hitting", WeaponHittingEvent.class,
                                                                                    WeaponHittingEvent::new);

    private @Nullable WeaponType weapon;
    private @Nullable Unit attackerUnit;
    private @Nullable Unit targetUnit;

    private boolean cancelled;

    /**
     * Creates a {@link WeaponHittingEvent} instance that is not filled.
     */
    private WeaponHittingEvent() {
        this.weapon       = null;
        this.attackerUnit = null;
        this.targetUnit   = null;

        this.cancelled = false;
    }

    /**
     * @return the weapon
     * @throws IllegalStateException if the event is not filled
     */
    public @NotNull WeaponType getWeapon() {
        WeaponType filled = this.weapon;

        if (filled == null) {
            throw Exceptions.newIllegalStateException("The event {0} is not filled.", TYPE);
        }

        return filled;
    }

    /**
     * @return the attacking unit, or {@code null} if it no longer lives
     */
    public @Nullable Unit findAttackerUnit() {
        return this.attackerUnit;
    }

    /**
     * @return the target unit
     * @throws IllegalStateException if the event is not filled
     */
    public @NotNull Unit getTargetUnit() {
        Unit filled = this.targetUnit;

        if (filled == null) {
            throw Exceptions.newIllegalStateException("The event {0} is not filled.", TYPE);
        }

        return filled;
    }

    /**
     * @return {@code true} if a listener cancelled the hit, so it misses, {@code false} otherwise
     */
    public boolean isCancelled() {
        return this.cancelled;
    }

    /**
     * Sets whether the hit is cancelled, so it misses.
     *
     * @param cancelled whether the hit misses
     * @throws IllegalStateException if no dispatch of the event runs
     */
    public void setCancelled(boolean cancelled) {
        this.checkDispatching();

        this.cancelled = cancelled;
    }


    /**
     * Fills the event and clears the cancellation.
     *
     * @param weapon       the weapon
     * @param attackerUnit the attacking unit, or {@code null} if it no longer lives
     * @param targetUnit   the target unit
     * @throws IllegalStateException if the event is not open for filling
     */
    public void reset(@NotNull WeaponType weapon, @Nullable Unit attackerUnit, @NotNull Unit targetUnit) {
        this.checkFilling();

        this.weapon       = weapon;
        this.attackerUnit = attackerUnit;
        this.targetUnit   = targetUnit;

        this.cancelled = false;
    }
}
