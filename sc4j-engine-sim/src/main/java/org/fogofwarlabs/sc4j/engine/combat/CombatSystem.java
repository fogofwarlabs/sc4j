package org.fogofwarlabs.sc4j.engine.combat;

import org.fogofwarlabs.sc4j.engine.content.type.WeaponType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Decides and carries out attacks: the targeting role ({@link Targeting}: whether a unit can attack and reach a target, which target it acquires),
 * the weapon role ({@link WeaponFire}: the mounts, their cooldowns, firing), pursuing an attack target, hit points and dealing damage. Orders,
 * animations (weapon fire), abilities, computer players and the client call it; the rules of a mod (damage types, armor, splash, retaliation)
 * live in its implementation or its hooks. Starting an attack is an order of the unit, not an operation of this system. Who is an enemy is the
 * player relations of the game ({@link org.fogofwarlabs.sc4j.engine.game.PlayerRelations}).
 * <p>
 * Determinism contract: the checks read the game state only, draw no random value and allocate nothing. {@link #pursueTarget} and
 * {@link #dealDamage} run at the point of the tick their caller runs, draw random values only from the game generator with the sources the
 * implementation documents (animation programs they start included, within the run budget of the animation system) and visit affected units in
 * spatial index order.
 */
public interface CombatSystem extends GameSystem, Targeting, WeaponFire {
    /**
     * The key of the combat system.
     */
    @NotNull SystemKey<CombatSystem> KEY = SystemKey.of("combat", CombatSystem.class);

    /**
     * Returns the hit points of a unit, which this system keeps per unit. The standard combat system keeps
     * {@link org.fogofwarlabs.sc4j.engine.math.FixedPointUtils#FRACTION_BITS} fraction bits.
     *
     * @param unit the unit
     * @return the hit points in this system's fixed-point unit
     */
    int getHitPoints(@NotNull Unit unit);

    /**
     * Returns the hit points of a unit at full health: those of its type after its owner's modifiers.
     *
     * @param unit the unit
     * @return the full hit points in this system's fixed-point unit, {@code 0} for a unit without type or owner
     */
    int getMaximumHitPoints(@NotNull Unit unit);

    /**
     * Sets the hit points of a unit, for a unit that is placed, built or healed; damage goes through {@link #dealDamage}.
     *
     * @param unit      the unit
     * @param hitPoints the hit points in this system's fixed-point unit
     */
    void setHitPoints(@NotNull Unit unit, int hitPoints);

    /**
     * Returns how many units a unit killed since it was made.
     *
     * @param unit the unit
     * @return the kill count
     */
    int getKillCount(@NotNull Unit unit);

    /**
     * Keeps a unit after the target of its attack: it moves towards the target until the target is in range. The pursuit ends when the unit
     * arrived without reaching the target or another system took the unit over.
     *
     * @param unit       the attacking unit
     * @param targetUnit the target unit
     * @return {@code true} if the pursuit goes on, {@code false} if it ended
     */
    boolean pursueTarget(@NotNull Unit unit, @NotNull Unit targetUnit);

    /**
     * Deals damage to a unit that armor and damage layers no longer reduce; a unit whose hit points run out dies.
     *
     * @param targetUnit   the damaged unit
     * @param amount       the damage, in the implementation's fixed-point unit
     * @param attackerUnit the attacking unit, or {@code null} without attacker
     */
    void dealDamage(@NotNull Unit targetUnit, int amount, @Nullable Unit attackerUnit);

    /**
     * Deals the damage of one hit of a weapon to a unit: the weapon's damage after the attacker's modifiers, reduced by the unit's damage layers
     * ({@link org.fogofwarlabs.sc4j.engine.rules.combat.DamageLayer}) and armor by the rules of the implementation, then {@link #dealDamage}. A
     * projectile system calls it when a projectile arrives.
     *
     * @param weapon       the weapon
     * @param attackerUnit the attacking unit, or {@code null} if it no longer lives
     * @param targetUnit   the hit unit
     */
    void dealWeaponDamage(@NotNull WeaponType weapon, @Nullable Unit attackerUnit, @NotNull Unit targetUnit);

    /**
     * Deals the damage of one hit of a weapon at a point: the hit of {@link #dealWeaponDamage} on the target, if there is one, and, for an
     * implementation with splash damage, the units around the point. A projectile system that does not home calls it where its projectile
     * lands. The default hits only the target.
     *
     * @param weapon       the weapon
     * @param attackerUnit the attacking unit, or {@code null} if it no longer lives
     * @param targetUnit   the unit hit at the point, or {@code null} if the hit lands on no unit
     * @param x            the x coordinate of the point
     * @param y            the y coordinate of the point
     */
    default void dealWeaponDamageAt(@NotNull WeaponType weapon, @Nullable Unit attackerUnit, @Nullable Unit targetUnit, int x, int y) {
        if (targetUnit != null) {
            this.dealWeaponDamage(weapon, attackerUnit, targetUnit);
        }
    }
}
