package org.fogofwarlabs.sc4j.engine.combat;

import org.fogofwarlabs.sc4j.engine.content.type.WeaponType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Fires the weapons of units: the weapon role of a combat system ({@link CombatSystem}). Attack behaviors and animation effects fire; the client
 * and the computer players read the mounts and their cooldowns.
 * <p>
 * Determinism contract: the queries change nothing and allocate nothing; {@link #fireWeapon} runs at the point of the tick its caller runs, draws
 * random values only from the game generator with the sources the implementation documents and allocates nothing.
 */
public interface WeaponFire {
    /**
     * Returns the number of weapon mounts of a unit.
     *
     * @param unit the unit
     * @return the mount count, {@code 0} for a unit without weapons
     */
    int getMountCount(@NotNull Unit unit);

    /**
     * Returns the weapon of one mount of a unit.
     *
     * @param unit       the unit
     * @param mountIndex the mount index
     * @return the weapon, or {@code null} if the unit has no mount of the index
     */
    @Nullable WeaponType getWeapon(@NotNull Unit unit, int mountIndex);

    /**
     * Returns how many ticks a mount of a unit still needs before it is ready.
     *
     * @param unit       the unit
     * @param mountIndex the mount index
     * @return the remaining ticks, {@code 0} if the mount is ready
     */
    int getRemainingCooldown(@NotNull Unit unit, int mountIndex);


    /**
     * Fires the mount a unit attacks a target with if the mount is ready and the target can be attacked and is in range; the mount then waits
     * for its weapon's cooldown.
     *
     * @param unit       the attacking unit
     * @param targetUnit the target unit
     * @return {@code true} if the weapon fired, {@code false} otherwise
     */
    boolean fireWeapon(@NotNull Unit unit, @NotNull Unit targetUnit);

    /**
     * Fires one mount of a unit at a target if the mount is ready, its weapon selects the target, the target can be attacked and is within the
     * range of that weapon; the mount then waits for its weapon's cooldown. An animation program that names its mount fires this way.
     *
     * @param unit       the attacking unit
     * @param mountIndex the mount index
     * @param targetUnit the target unit
     * @return {@code true} if the weapon fired, {@code false} otherwise, also for a mount index the unit does not have
     */
    boolean fireWeapon(@NotNull Unit unit, int mountIndex, @NotNull Unit targetUnit);
}
