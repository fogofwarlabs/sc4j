package org.fogofwarlabs.sc4j.engine.combat;

import org.fogofwarlabs.sc4j.engine.content.type.WeaponType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.PlayerRelations;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.lifecycle.DamageCredit;
import org.fogofwarlabs.sc4j.engine.lifecycle.RemovalCause;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitLifecycle;
import org.fogofwarlabs.sc4j.engine.math.FixedPointUtils;
import org.fogofwarlabs.sc4j.engine.rules.combat.DamageLayer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Decides and carries out attacks: the targeting role ({@link Targeting}: whether a unit can attack and reach a target, which mount it attacks
 * with, which target it acquires), the weapon role ({@link WeaponFire}: the mounts, their cooldowns, firing), hit points and dealing damage.
 * Damage types, armor, splash and retaliation are rules of the implementation or of its event listeners. Enemies are given by the player
 * relations of the game ({@link PlayerRelations}). A unit in the game off the map ({@link Unit#isInWorld()}) neither attacks nor is a target
 * ({@link #canAttack}, {@link #findTarget}, {@link #fireWeapon}).
 * <p>
 * Events: an implementation publishes them at the points where its rules have them, and {@link StandardCombatSystem} publishes all of them. It
 * asks {@link WeaponRangingEvent} for the maximum range of a weapon against a target, asks {@link WeaponFiringEvent} before a mount fires and
 * announces {@link WeaponFiredEvent} after it fired, asks {@link WeaponHittingEvent} before a weapon hit on a target unit deals damage, asks
 * {@link UnitDamagingEvent} before damage reaches the hit points of a unit and announces {@link UnitDamagedEvent} after it did, before a lethal
 * hit removes the unit with the credit of the damage ({@link UnitLifecycle#remove(Unit, RemovalCause, DamageCredit)}).
 * <p>
 * Determinism contract: the checks read the simulation state only, draw no random value and allocate nothing. {@link #dealDamage} runs at the
 * point of the tick its caller runs, draw random values only from the game's random generator with the sources the
 * implementation documents (animation programs they start included, within the run budget of the animation system) and visit affected units in
 * spatial index order.
 */
public interface CombatSystem extends GameSystem, Targeting, WeaponFire {
    /**
     * The key of the combat system.
     */
    @NotNull SystemKey<CombatSystem> KEY = SystemKey.of("combat", CombatSystem.class);

    /**
     * Returns the hit points of a unit. {@link StandardCombatSystem} keeps
     * {@link FixedPointUtils#FRACTION_BITS} fraction bits.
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
     * Sets the hit points of a unit. Damage goes through {@link #dealDamage}.
     *
     * @param unit      the unit
     * @param hitPoints the hit points in this system's fixed-point unit
     */
    void setHitPoints(@NotNull Unit unit, int hitPoints);

    /**
     * Returns how many units a unit killed since it was spawned.
     *
     * @param unit the unit
     * @return the kill count
     */
    int getKillCount(@NotNull Unit unit);

    /**
     * Deals damage to a unit, ignoring armor and damage layers; a unit whose hit points run out dies.
     *
     * @param targetUnit the damaged unit
     * @param amount     the damage, in the implementation's fixed-point unit
     * @param credit     who is credited with the damage and a death it causes, or {@code null} for nobody
     */
    void dealDamage(@NotNull Unit targetUnit, int amount, @Nullable DamageCredit credit);

    /**
     * Deals the damage of one hit of a weapon to a unit: the weapon's damage after the attacker's modifiers, reduced by the unit's damage layers
     * ({@link DamageLayer}) and armor by the rules of the implementation, then {@link #dealDamage}.
     *
     * @param weapon       the weapon
     * @param attackerUnit the attacking unit, or {@code null} if it no longer lives
     * @param targetUnit   the hit unit
     */
    void dealWeaponDamage(@NotNull WeaponType weapon, @Nullable Unit attackerUnit, @NotNull Unit targetUnit);

    /**
     * Deals the damage of one hit of a weapon at a point: the hit of {@link #dealWeaponDamage} on the target, if there is one, and, for an
     * implementation with splash damage, the units around the point.
     *
     * @param weapon       the weapon
     * @param attackerUnit the attacking unit, or {@code null} if it no longer lives
     * @param targetUnit   the unit hit at the point, or {@code null} if the hit lands on no unit
     * @param x            the x coordinate of the point
     * @param y            the y coordinate of the point
     * @implSpec Hits only the target through {@link #dealWeaponDamage}, if there is one.
     */
    default void dealWeaponDamageAt(@NotNull WeaponType weapon, @Nullable Unit attackerUnit, @Nullable Unit targetUnit, int x, int y) {
        if (targetUnit != null) {
            this.dealWeaponDamage(weapon, attackerUnit, targetUnit);
        }
    }
}
