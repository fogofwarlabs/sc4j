package org.fogofwarlabs.sc4j.engine.combat;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.type.WeaponType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.event.EventType;
import org.fogofwarlabs.sc4j.engine.event.PreEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Asks for the maximum range of a weapon of a unit against one target, after the attacker's stat modifiers: a listener changes the range
 * ({@link #setRange}), for example to add a bonus against small targets, and a later listener may change it again.
 * <p>
 * Previews and read views also ask it between ticks, for example a client that shows whether a unit attacks, so its listeners change no state.
 */
public final class WeaponRangingEvent extends PreEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<WeaponRangingEvent> TYPE = EventType.pre("combat.weapon-ranging", WeaponRangingEvent.class,
                                                                                    WeaponRangingEvent::new);

    private @Nullable Unit attackerUnit;
    private @Nullable WeaponType weapon;
    private @Nullable Unit targetUnit;

    private int range;

    /**
     * Creates a {@link WeaponRangingEvent} instance that is not filled.
     */
    private WeaponRangingEvent() {
        this.attackerUnit = null;
        this.weapon       = null;
        this.targetUnit   = null;

        this.range = 0;
    }

    /**
     * @return the attacking unit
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
     * @return the maximum range, in world units
     */
    public int getRange() {
        return this.range;
    }

    /**
     * Sets the maximum range.
     *
     * @param range the maximum range, in world units
     * @throws IllegalStateException if no dispatch of the event runs
     */
    public void setRange(int range) {
        this.checkDispatching();

        this.range = range;
    }


    /**
     * Fills the event.
     *
     * @param attackerUnit the attacking unit
     * @param weapon       the weapon
     * @param targetUnit   the target unit
     * @param range        the maximum range after the attacker's stat modifiers, in world units
     * @throws IllegalStateException if the event is not open for filling
     */
    public void reset(@NotNull Unit attackerUnit, @NotNull WeaponType weapon, @NotNull Unit targetUnit, int range) {
        this.checkFilling();

        this.attackerUnit = attackerUnit;
        this.weapon       = weapon;
        this.targetUnit   = targetUnit;

        this.range = range;
    }
}
