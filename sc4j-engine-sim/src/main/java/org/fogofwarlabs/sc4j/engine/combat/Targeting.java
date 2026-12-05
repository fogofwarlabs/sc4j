package org.fogofwarlabs.sc4j.engine.combat;

import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Decides what a unit may attack: the targeting role of a combat system ({@link CombatSystem}). Attack behaviors, abilities, the computer players
 * and the client ask it whether a unit can attack a target, reaches it, and which target a unit acquires on its own.
 * <p>
 * Determinism contract: the checks read the game state only, change nothing, draw no random value and allocate nothing; equally good targets
 * are chosen in the documented order of the implementation.
 */
public interface Targeting {
    /**
     * Checks whether a unit can attack a target at all: it has a weapon for the target and the target can be attacked.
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
     * Returns the weapon mount a unit attacks a target with.
     *
     * @param unit       the attacking unit
     * @param targetUnit the target unit
     * @return the mount index, or {@code -1} if the unit has no mount for the target
     */
    int getTargetMount(@NotNull Unit unit, @NotNull Unit targetUnit);

    /**
     * Finds the target a unit acquires on its own, for example a guarding unit or a unit that moves attacking.
     *
     * @param unit the searching unit
     * @return the target, or {@code null} if the unit acquires none
     */
    @Nullable Unit findTarget(@NotNull Unit unit);
}
