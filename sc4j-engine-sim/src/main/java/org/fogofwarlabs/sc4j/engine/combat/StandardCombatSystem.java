package org.fogofwarlabs.sc4j.engine.combat;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.WeaponProperties;
import org.fogofwarlabs.sc4j.engine.content.type.Stat;
import org.fogofwarlabs.sc4j.engine.content.type.WeaponType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.PlayerRelations;
import org.fogofwarlabs.sc4j.engine.game.system.ColumnRegistrar;
import org.fogofwarlabs.sc4j.engine.lifecycle.DamageCredit;
import org.fogofwarlabs.sc4j.engine.lifecycle.RemovalCause;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitLifecycle;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitSpawnedEvent;
import org.fogofwarlabs.sc4j.engine.math.FixedPointUtils;
import org.fogofwarlabs.sc4j.engine.projectile.ProjectileSystem;
import org.fogofwarlabs.sc4j.engine.rules.ContentRules;
import org.fogofwarlabs.sc4j.engine.rules.combat.DamageLayer;
import org.fogofwarlabs.sc4j.engine.rules.combat.WeaponMount;
import org.fogofwarlabs.sc4j.engine.spatial.SpatialIndex;
import org.fogofwarlabs.sc4j.engine.visibility.VisibilitySystem;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Attacks and deals damage with the weapon mounts of the unit types: the engine default {@link CombatSystem}. It declares unit columns for the
 * hit points, the kill counts and the ready ticks of the weapon mounts ({@link #declareColumns}).
 * {@snippet :
 * builder.useSystem(CombatSystem.KEY, context -> new StandardCombatSystem.Builder().setMinimumDamage(FixedPointUtils.ONE / 2).build());
 *}
 * <p>
 * Hit points and the points of damage layers have {@link FixedPointUtils#FRACTION_BITS} fraction bits; table values are whole points. A unit can
 * attack a target its owner detects ({@link VisibilitySystem#isDetected}) with a mount of its type ({@link UnitProperties#WEAPONS}) whose weapon
 * filter ({@link WeaponProperties#TARGETS}) and mount filter select the target's type; the relation of the owners does not count, so an attack
 * order may pick a unit of the attacker's own owner. The unit attacks with the first mount whose filters also select the relation of the target's
 * owner (an enemy, {@link PlayerRelations#isEnemy}, unless a filter lists relations), or else with the first mount for the target's type. A unit
 * without type or owner is never a target. The range is the Euclidean distance between the unit bounds ({@link Game#getUnitBounds()}), from the
 * weapon's minimum range up to its maximum range after the {@link Stat#WEAPON_RANGE} modifiers and the listeners of {@link WeaponRangingEvent}. A
 * mount is ready again after the weapon's cooldown after the {@link Stat#WEAPON_COOLDOWN} modifiers, at least one tick; the listeners of
 * {@link WeaponFiringEvent} may hold a ready mount back, and every shot is announced ({@link WeaponFiredEvent}). A unit acquires on its own the
 * nearest unit it can attack, sees ({@link VisibilitySystem#isUnitVisible}) and has a mount for with the relation of its owner, between the
 * minimum range of that mount's weapon and its target acquisition range after the {@link Stat#TARGET_ACQUISITION_RANGE} modifiers
 * ({@link #findTarget}). The modifiers are those of the content's {@link ContentRules}. A weapon with a projectile launches it with the game's
 * projectile system ({@link #fireWeapon}).
 * <p>
 * A weapon hit ({@link #dealWeaponDamage}) first asks whether it misses ({@link WeaponHittingEvent}); a missed hit deals no damage. The damage is the
 * weapon damage after the {@link Stat#WEAPON_DAMAGE} modifiers times the damage factor. The damage layers of the hit unit's type
 * ({@link ContentRules#getDamageLayers}) absorb their parts in chain order ({@link DamageLayer#absorbDamage}); the armor ({@link Stat#ARMOR}) is
 * taken off the rest, down to {@code 0}; the listeners change the rest ({@link UnitDamagingEvent}); a hit no layer absorbed any of deals at least
 * the minimum damage ({@link Builder#setMinimumDamage}). Damage without weapon ({@link #dealDamage}) asks the same listeners. Each damage is
 * announced ({@link UnitDamagedEvent}); a unit whose hit points run out is then removed ({@link UnitLifecycle#remove} with
 * {@link RemovalCause#DEATH} and the credit of the attacker), and a living attacker counts the kill in its {@link #KILL_COUNT} column.
 * <p>
 * A weapon with a splash profile ({@link WeaponProperties#SPLASH}) hits every unit whose bounds lie within its outermost ring around the point
 * of the hit, with the share of the first ring that reaches the unit. The weapon's filter and its splash targets
 * ({@link WeaponProperties#SPLASH_TARGETS}) select the units; the attacker is never hit. The target takes at least the share of the innermost
 * ring and is hit first, then the other units in spatial index order.
 * <p>
 * A spawned unit gets the hit points of its type after the {@link Stat#HIT_POINTS} modifiers and every damage layer of its type full
 * ({@link DamageLayer#getMaximumPoints}).
 * <p>
 * Determinism contract: the system draws no random value and allocates nothing after it is attached; it publishes its events in hit order.
 * Its state is in its unit columns, part of the unit pool's state hash.
 */
public class StandardCombatSystem implements CombatSystem {
    /**
     * The unit column holding the number of units a unit killed, {@code 0} for a spawned unit.
     */
    public static final @NotNull ColumnKey<IntColumn> KILL_COUNT = ColumnKey.ofInt("combat.kill-count", 0, ColumnReset.ON_ALLOCATE);
    /**
     * The unit column of the hit points, in the fixed-point unit of this system.
     */
    private static final @NotNull ColumnKey<IntColumn> HIT_POINTS = ColumnKey.ofInt("combat.hit-points", 0, ColumnReset.ON_ALLOCATE);
    /**
     * The name of the unit column of the ready ticks of the mounts.
     */
    private static final @NotNull String READY_TICKS_NAME = "combat.mount-ready-ticks";

    /**
     * Builds {@link StandardCombatSystem} instances: the minimum damage.
     */
    public static final class Builder {
        private int minimumDamage;

        /**
         * Creates a {@link Builder} instance with the neutral settings: no minimum damage.
         */
        public Builder() {
            this.minimumDamage = 0;
        }

        /**
         * Sets the smallest damage a hit deals to the hit points when no damage layer absorbed any of it.
         *
         * @param minimumDamage the damage with {@link FixedPointUtils#FRACTION_BITS} fraction bits, at least {@code 0}
         * @return this instance for chaining
         * @throws IllegalArgumentException if the damage is negative
         */
        public @NotNull Builder setMinimumDamage(int minimumDamage) {
            if (minimumDamage < 0) {
                throw Exceptions.newIllegalArgumentException("Invalid minimum damage: {0}", minimumDamage);
            }

            this.minimumDamage = minimumDamage;

            return this;
        }

        /**
         * Builds a {@link StandardCombatSystem} instance with these settings.
         *
         * @return the built {@link StandardCombatSystem} instance
         */
        public @NotNull StandardCombatSystem build() {
            return new StandardCombatSystem(this);
        }
    }

    private static <T> @NotNull T requireAttached(@Nullable T value) {
        if (value == null) {
            throw Exceptions.newIllegalStateException("The standard combat system is not attached.");
        }

        return value;
    }


    private final int minimumDamage;

    private @Nullable ColumnKey<IntColumn> readyTicks;

    private @Nullable Game game;
    private @Nullable CombatHealth health;
    private @Nullable CombatTargeting targeting;
    private @Nullable CombatWeapons weapons;

    /**
     * Creates a {@link StandardCombatSystem} instance with the default settings of {@link Builder}; it serves nothing until it is attached.
     */
    public StandardCombatSystem() {
        this(new Builder());
    }

    /**
     * Creates a {@link StandardCombatSystem} instance with the settings of a builder.
     *
     * @param builder the builder
     */
    protected StandardCombatSystem(@NotNull Builder builder) {
        this.minimumDamage = builder.minimumDamage;

        this.readyTicks = null;

        this.game      = null;
        this.health    = null;
        this.targeting = null;
        this.weapons   = null;
    }

    /**
     * Declares the columns this system keeps per entity; the game creates them in its pools after the columns of the game definition, in system
     * registration order. Called once per game, after every system is created and before the pools exist.
     * <p>
     * Declares the unit columns of this system: the hit points, the kill count and the ready ticks of the mounts, one value per mount index up
     * to the largest number of weapon mounts of a unit type of the content.
     *
     * @param registrar receives the columns
     */
    @Override
    public void declareColumns(@NotNull ColumnRegistrar registrar) {
        int mountCount = CombatTables.findMountCount(registrar.getContentDefinition());
        ColumnKey<IntColumn> mountReadyTicks = ColumnKey.ofInts(READY_TICKS_NAME, Math.max(1, mountCount), 0, ColumnReset.ON_ALLOCATE);

        this.readyTicks = mountReadyTicks;

        registrar.addColumn(Unit.KIND, HIT_POINTS);
        registrar.addColumn(Unit.KIND, KILL_COUNT);
        registrar.addColumn(Unit.KIND, mountReadyTicks);
    }

    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     * <p>
     * Resolves the mounts and filters of every unit type and the filter and splash profile of every weapon type, binds the unit columns, the
     * channels of its events, the visibility system, the spatial index and the projectile system, and listens to {@link UnitSpawnedEvent}.
     *
     * @param game the game
     * @throws IllegalArgumentException if the unit pool lacks a column of {@link #declareColumns} or a mount or a filter names an unregistered type
     * @throws IllegalStateException    if the game has no visibility system, spatial index or projectile system
     */
    @Override
    public void attach(@NotNull Game game) {
        EntityPool<Unit> units = game.getPool(Unit.KIND);
        CombatTables tables = new CombatTables(game);
        CombatHealth unitHealth = new CombatHealth(game, tables, this.minimumDamage, units.getColumn(HIT_POINTS), units.getColumn(KILL_COUNT));
        CombatTargeting unitTargeting = new CombatTargeting(game, tables, unitHealth);

        this.game      = game;
        this.health    = unitHealth;
        this.targeting = unitTargeting;
        this.weapons   = new CombatWeapons(game, tables, unitHealth, unitTargeting, units.getColumn(requireAttached(this.readyTicks)));

        game.getEvents().addListener(UnitSpawnedEvent.TYPE, this::onUnitSpawned);
    }

    /**
     * Returns the hit points of a unit.
     *
     * @param unit the unit
     * @return the hit points with {@link FixedPointUtils#FRACTION_BITS} fraction bits
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public int getHitPoints(@NotNull Unit unit) {
        return requireAttached(this.health).getHitPoints(unit);
    }

    /**
     * Returns the hit points of a unit at full health: those of its type after its owner's modifiers.
     * <p>
     * The full hit points are the type's {@link UnitProperties#HIT_POINTS} after the owner's {@link Stat#HIT_POINTS} modifiers.
     *
     * @param unit the unit
     * @return the full hit points with {@link FixedPointUtils#FRACTION_BITS} fraction bits, {@code 0} for a unit without type or owner
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public int getMaximumHitPoints(@NotNull Unit unit) {
        return requireAttached(this.health).getMaximumHitPoints(unit);
    }

    /**
     * Sets the hit points of a unit. Damage goes through {@link #dealDamage}.
     *
     * @param unit      the unit
     * @param hitPoints the hit points with {@link FixedPointUtils#FRACTION_BITS} fraction bits
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void setHitPoints(@NotNull Unit unit, int hitPoints) {
        requireAttached(this.health).setHitPoints(unit, hitPoints);
    }

    /**
     * Returns how many units a unit killed since it was spawned.
     *
     * @param unit the unit
     * @return the kill count
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public int getKillCount(@NotNull Unit unit) {
        return requireAttached(this.health).getKillCount(unit);
    }

    /**
     * Returns the weapon mounts of a unit, in the order the unit chooses among them.
     * <p>
     * The mounts are those of the unit's type ({@link UnitProperties#WEAPONS}).
     *
     * @param unit the unit
     * @return the mounts, unmodifiable, empty for a unit without type
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public @NotNull List<@NotNull WeaponMount> getMounts(@NotNull Unit unit) {
        return requireAttached(this.weapons).getMounts(unit);
    }

    /**
     * Returns how many ticks a mount of a unit still needs before it is ready.
     *
     * @param unit  the unit
     * @param mount the mount, one of the unit's mounts
     * @return the remaining ticks, {@code 0} if the mount is ready
     * @throws IllegalArgumentException if the mount is not one of the unit's mounts
     * @throws IllegalStateException    if the system is not attached
     */
    @Override
    public int getRemainingCooldown(@NotNull Unit unit, @NotNull WeaponMount mount) {
        return requireAttached(this.weapons).getRemainingCooldown(unit, mount);
    }


    /**
     * Gives a spawned unit the hit points of its type after its owner's {@link Stat#HIT_POINTS} modifiers and fills every damage layer of its
     * type.
     *
     * @param event the event of the spawned unit
     * @throws IllegalStateException if the system is not attached
     */
    protected void onUnitSpawned(@NotNull UnitSpawnedEvent event) {
        requireAttached(this.health).fill(event.getUnit());
    }

    /**
     * Checks whether a unit can attack a target at all, for example the target of an attack order a player picked: it has a weapon for the
     * target and the target can be attacked.
     * <p>
     * The target must be another unit with hit points above {@code 0}, both units must have an owner, neither unit may be in the game off the map
     * ({@link Unit#isInWorld()}), the unit's owner must detect the target ({@link VisibilitySystem#isDetected}), and a mount of the unit must have
     * filters that select the target's type. The relation of the owners does not count.
     *
     * @param unit       the attacking unit
     * @param targetUnit the target unit, or {@code null} for none
     * @return {@code true} if the unit can attack the target, {@code false} otherwise or without target
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public boolean canAttack(@NotNull Unit unit, @Nullable Unit targetUnit) {
        return requireAttached(this.targeting).canAttack(unit, targetUnit);
    }

    /**
     * Checks whether a target is within the range of the weapon a unit would use against it.
     *
     * @param unit       the attacking unit
     * @param targetUnit the target unit
     * @return {@code true} if the target is in range, {@code false} otherwise
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public boolean isInRange(@NotNull Unit unit, @NotNull Unit targetUnit) {
        return requireAttached(this.targeting).isInRange(unit, targetUnit);
    }

    /**
     * Finds the weapon mount a unit attacks a target with.
     * <p>
     * The mount is the first mount of the unit's type whose weapon filter and mount filter select the target's type and the relation of its owner
     * (an enemy unless a filter lists the relations), or else the first mount whose filters select the target's type.
     *
     * @param unit       the attacking unit
     * @param targetUnit the target unit
     * @return the mount, or {@code null} if the unit has no mount for the target or either unit has no type
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public @Nullable WeaponMount findTargetMount(@NotNull Unit unit, @NotNull Unit targetUnit) {
        return requireAttached(this.targeting).findTargetMount(unit, targetUnit);
    }

    /**
     * Finds the target a unit acquires on its own, for example a guarding unit or a unit that moves attacking.
     * <p>
     * The target is the nearest unit the unit can attack ({@link #canAttack}) that its owner sees ({@link VisibilitySystem#isUnitVisible}) and that
     * a mount selects with the relation of its owner (an enemy unless a filter lists the relations). The distance between the unit bounds must lie
     * between the minimum range of that mount's weapon and the unit's target acquisition range after the {@link Stat#TARGET_ACQUISITION_RANGE}
     * modifiers, in world units; equally near units go in spatial index order ({@link SpatialIndex#findInRectangle}).
     *
     * @param unit the searching unit
     * @return the target, or {@code null} if no unit is in range, the unit has no type or owner or it is in the game off the map
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public @Nullable Unit findTarget(@NotNull Unit unit) {
        return requireAttached(this.targeting).findTarget(unit);
    }

    /**
     * Sets how many ticks a mount of a unit still needs before it is ready, for example to share a cooldown between two mounts.
     *
     * @param unit  the unit
     * @param mount the mount, one of the unit's mounts
     * @param ticks the remaining ticks, {@code 0} to make the mount ready
     * @throws IllegalArgumentException if the mount is not one of the unit's mounts or the ticks are negative
     * @throws IllegalStateException    if the system is not attached
     */
    @Override
    public void setRemainingCooldown(@NotNull Unit unit, @NotNull WeaponMount mount, int ticks) {
        requireAttached(this.weapons).setRemainingCooldown(unit, mount, ticks);
    }

    /**
     * Fires one mount of a unit at a target if the mount is ready, its weapon selects the target, the target can be attacked and is within the
     * range of that weapon; the mount then waits for its weapon's cooldown.
     * <p>
     * Events: asks {@link WeaponFiringEvent} before the shot, which a listener cancels, and announces {@link WeaponFiredEvent} after the cooldown
     * started and the projectile was launched, before a weapon without a launched projectile deals its hit.
     * <p>
     * A weapon with a projectile launches it with the game's projectile system ({@link ProjectileSystem#launch(WeaponType, Unit, Unit)}), which hits
     * on arrival; a weapon without one, or whose projectile is not launched, hits the target at once ({@link #dealWeaponDamage}).
     *
     * @param unit       the attacking unit
     * @param mount      the mount, one of the unit's mounts
     * @param targetUnit the target unit
     * @return {@code true} if the weapon fired, {@code false} otherwise, also for a mount that is not one of the unit's mounts
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public boolean fireWeapon(@NotNull Unit unit, @NotNull WeaponMount mount, @NotNull Unit targetUnit) {
        return requireAttached(this.weapons).fireWeapon(unit, mount, targetUnit);
    }

    /**
     * Deals damage to a unit, ignoring armor and damage layers; a unit whose hit points run out dies.
     * <p>
     * The damage has {@link FixedPointUtils#FRACTION_BITS} fraction bits; the listeners of {@link UnitDamagingEvent} change it, a living credited
     * attacker counts the kill, and a unit without hit points takes none.
     *
     * @param targetUnit the damaged unit
     * @param amount     the damage, in the implementation's fixed-point unit
     * @param credit     who is credited with the damage and a death it causes, or {@code null} for nobody
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void dealDamage(@NotNull Unit targetUnit, int amount, @Nullable DamageCredit credit) {
        requireAttached(this.health).dealDamage(targetUnit, amount, credit);
    }

    /**
     * Deals the damage of one hit of a weapon to a unit: the weapon's damage after the attacker's modifiers, reduced by the unit's damage layers
     * ({@link DamageLayer}) and armor by the rules of the implementation, then {@link #dealDamage}.
     * <p>
     * The hit applies the miss question ({@link WeaponHittingEvent}), the weapon damage and factor, the splash share, the damage layers, armor, the
     * damage question ({@link UnitDamagingEvent}) and the minimum damage; without attacker the weapon's table damage counts. A splash weapon hits
     * around the target's position.
     *
     * @param weapon       the weapon
     * @param attackerUnit the attacking unit, or {@code null} if it no longer lives
     * @param targetUnit   the hit unit
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void dealWeaponDamage(@NotNull WeaponType weapon, @Nullable Unit attackerUnit, @NotNull Unit targetUnit) {
        requireAttached(this.weapons).dealWeaponDamage(weapon, attackerUnit, targetUnit);
    }

    /**
     * Deals the damage of one hit of a weapon at a point: the hit of {@link #dealWeaponDamage} on the target, if there is one, and, for an
     * implementation with splash damage, the units around the point.
     * <p>
     * With a target, the listeners of {@link WeaponHittingEvent} decide first whether the hit misses. The hit then reaches the target alone, or with
     * a splash weapon also every unit around the point the splash reaches.
     *
     * @param weapon       the weapon
     * @param attackerUnit the attacking unit, or {@code null} if it no longer lives
     * @param targetUnit   the unit hit at the point, or {@code null} if the hit lands on no unit
     * @param x            the x coordinate of the point
     * @param y            the y coordinate of the point
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void dealWeaponDamageAt(@NotNull WeaponType weapon, @Nullable Unit attackerUnit, @Nullable Unit targetUnit, int x, int y) {
        requireAttached(this.weapons).dealWeaponDamageAt(weapon, attackerUnit, targetUnit, x, y);
    }
}
