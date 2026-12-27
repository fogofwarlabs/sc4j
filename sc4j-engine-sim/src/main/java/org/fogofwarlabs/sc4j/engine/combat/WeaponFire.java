package org.fogofwarlabs.sc4j.engine.combat;

import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.rules.combat.WeaponMount;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Fires the weapons of units and reads and sets the cooldowns of their mounts: the weapon role of a {@link CombatSystem}. A mount is one of the
 * {@link WeaponMount} objects of the unit's mounts ({@link #getMounts}), compared by identity.
 * <p>
 * Determinism contract: the queries change nothing and allocate nothing; {@link #fireWeapon} and {@link #setRemainingCooldown} run at the point of
 * the tick their caller runs, draw random values only from the game's random generator with the sources the implementation documents and allocate
 * nothing.
 */
public interface WeaponFire {
    /**
     * Returns the weapon mounts of a unit, in the order the unit chooses among them.
     *
     * @param unit the unit
     * @return the mounts, unmodifiable, empty for a unit without weapons
     */
    @NotNull List<@NotNull WeaponMount> getMounts(@NotNull Unit unit);

    /**
     * Returns how many ticks a mount of a unit still needs before it is ready.
     *
     * @param unit  the unit
     * @param mount the mount, one of the unit's mounts
     * @return the remaining ticks, {@code 0} if the mount is ready
     * @throws IllegalArgumentException if the mount is not one of the unit's mounts
     */
    int getRemainingCooldown(@NotNull Unit unit, @NotNull WeaponMount mount);


    /**
     * Sets how many ticks a mount of a unit still needs before it is ready, for example to share a cooldown between two mounts.
     *
     * @param unit  the unit
     * @param mount the mount, one of the unit's mounts
     * @param ticks the remaining ticks, {@code 0} to make the mount ready
     * @throws IllegalArgumentException      if the mount is not one of the unit's mounts or the ticks are negative
     * @throws UnsupportedOperationException if the implementation cannot set the cooldown of its units
     */
    void setRemainingCooldown(@NotNull Unit unit, @NotNull WeaponMount mount, int ticks);

    /**
     * Fires one mount of a unit at a target if the mount is ready, its weapon selects the target, the target can be attacked and is within the
     * range of that weapon; the mount then waits for its weapon's cooldown.
     * <p>
     * Events: asks {@link WeaponFiringEvent} before the shot, which a listener cancels, and announces {@link WeaponFiredEvent} after the cooldown
     * started and the projectile was launched, before a weapon without a launched projectile deals its hit.
     *
     * @param unit       the attacking unit
     * @param mount      the mount, one of the unit's mounts ({@link Targeting#findTargetMount} gives the mount the unit attacks the target with)
     * @param targetUnit the target unit
     * @return {@code true} if the weapon fired, {@code false} otherwise, also for a mount that is not one of the unit's mounts
     */
    boolean fireWeapon(@NotNull Unit unit, @NotNull WeaponMount mount, @NotNull Unit targetUnit);
}
