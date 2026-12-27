package org.fogofwarlabs.sc4j.engine.combat;

import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.rules.combat.WeaponMount;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Decides what a unit may attack: the targeting role of a {@link CombatSystem}. It answers whether a unit can attack a target a player picked,
 * whether it reaches it, which mount it attacks with, and which target a unit acquires on its own.
 * <p>
 * Determinism contract: the checks read the simulation state only, draw no random value and allocate nothing; equally good targets are chosen in
 * the documented order of the implementation; the listeners of the events they ask ({@link WeaponRangingEvent}) change no state either.
 */
public interface Targeting {
    /**
     * Checks whether a unit can attack a target at all, for example the target of an attack order a player picked: it has a weapon for the
     * target and the target can be attacked.
     *
     * @param unit       the attacking unit
     * @param targetUnit the target unit, or {@code null} for none
     * @return {@code true} if the unit can attack the target, {@code false} otherwise or without target
     */
    boolean canAttack(@NotNull Unit unit, @Nullable Unit targetUnit);

    /**
     * Checks whether a target is within the range of the weapon a unit would use against it.
     *
     * @param unit       the attacking unit
     * @param targetUnit the target unit
     * @return {@code true} if the target is in range, {@code false} otherwise
     */
    boolean isInRange(@NotNull Unit unit, @NotNull Unit targetUnit);

    /**
     * Finds the weapon mount a unit attacks a target with.
     *
     * @param unit       the attacking unit
     * @param targetUnit the target unit
     * @return the mount, one of the unit's mounts ({@link WeaponFire#getMounts}), or {@code null} if the unit has no mount for the target
     */
    @Nullable WeaponMount findTargetMount(@NotNull Unit unit, @NotNull Unit targetUnit);

    /**
     * Finds the target a unit acquires on its own, for example a guarding unit or a unit that moves attacking.
     *
     * @param unit the searching unit
     * @return the target, or {@code null} if the unit acquires none
     */
    @Nullable Unit findTarget(@NotNull Unit unit);
}
