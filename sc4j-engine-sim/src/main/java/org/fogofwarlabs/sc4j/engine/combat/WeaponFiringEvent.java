package org.fogofwarlabs.sc4j.engine.combat;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.event.EventType;
import org.fogofwarlabs.sc4j.engine.event.PreEvent;
import org.fogofwarlabs.sc4j.engine.rules.combat.WeaponMount;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Asks before a ready weapon mount fires at a target in its range. A cancelled shot is not fired ({@link #setCancelled}): the mount stays ready, so
 * the unit may fire in a later tick, for example once its turret faces the target. A listener may change its own state.
 * <p>
 * Every enabled listener is called, also once one cancelled the event; a later listener may set the cancellation again.
 */
public final class WeaponFiringEvent extends PreEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<WeaponFiringEvent> TYPE = EventType.pre("combat.weapon-firing", WeaponFiringEvent.class,
                                                                                   WeaponFiringEvent::new);

    private @Nullable Unit attackerUnit;
    private @Nullable WeaponMount mount;
    private @Nullable Unit targetUnit;

    private boolean cancelled;

    /**
     * Creates a {@link WeaponFiringEvent} instance that is not filled.
     */
    private WeaponFiringEvent() {
        this.attackerUnit = null;
        this.mount        = null;
        this.targetUnit   = null;

        this.cancelled = false;
    }

    /**
     * @return the firing unit
     * @throws IllegalStateException if the event is not filled
     */
    public @NotNull Unit getAttackerUnit() {
        Unit filled = this.attackerUnit;

        if (filled == null) {
            throw Exceptions.newIllegalStateException("The event {0} is not filled.", TYPE);
        }

        return filled;
    }

    /**
     * @return the weapon mount that fires
     * @throws IllegalStateException if the event is not filled
     */
    public @NotNull WeaponMount getMount() {
        WeaponMount filled = this.mount;

        if (filled == null) {
            throw Exceptions.newIllegalStateException("The event {0} is not filled.", TYPE);
        }

        return filled;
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
     * @return {@code true} if a listener cancelled the shot, {@code false} otherwise
     */
    public boolean isCancelled() {
        return this.cancelled;
    }

    /**
     * Sets whether the shot is cancelled.
     *
     * @param cancelled whether the mount does not fire
     * @throws IllegalStateException if no dispatch of the event runs
     */
    public void setCancelled(boolean cancelled) {
        this.checkDispatching();

        this.cancelled = cancelled;
    }


    /**
     * Fills the event and clears the cancellation.
     *
     * @param attackerUnit the firing unit
     * @param mount        the weapon mount that fires
     * @param targetUnit   the target unit
     * @throws IllegalStateException if the event is not open for filling
     */
    public void reset(@NotNull Unit attackerUnit, @NotNull WeaponMount mount, @NotNull Unit targetUnit) {
        this.checkFilling();

        this.attackerUnit = attackerUnit;
        this.mount        = mount;
        this.targetUnit   = targetUnit;

        this.cancelled = false;
    }
}
