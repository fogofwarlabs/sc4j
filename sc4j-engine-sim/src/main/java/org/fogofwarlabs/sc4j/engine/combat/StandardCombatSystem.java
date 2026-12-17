package org.fogofwarlabs.sc4j.engine.combat;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.collision.CollisionSystem;
import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.WeaponProperties;
import org.fogofwarlabs.sc4j.engine.content.type.Stat;
import org.fogofwarlabs.sc4j.engine.content.type.WeaponType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.UnitLifecycleState;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.PlayerRelations;
import org.fogofwarlabs.sc4j.engine.game.system.ColumnRegistrar;
import org.fogofwarlabs.sc4j.engine.hook.HookComposition;
import org.fogofwarlabs.sc4j.engine.hook.HookPoint;
import org.fogofwarlabs.sc4j.engine.lifecycle.RemovalCause;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitLifecycle;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitLifecycleListener;
import org.fogofwarlabs.sc4j.engine.math.FixedPointUtils;
import org.fogofwarlabs.sc4j.engine.movement.MovementSystem;
import org.fogofwarlabs.sc4j.engine.projectile.ProjectileSystem;
import org.fogofwarlabs.sc4j.engine.rules.ContentRules;
import org.fogofwarlabs.sc4j.engine.rules.combat.DamageLayer;
import org.fogofwarlabs.sc4j.engine.spatial.SpatialIndex;
import org.fogofwarlabs.sc4j.engine.visibility.VisibilitySystem;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Attacks and deals damage with the weapon mounts of the unit types: the engine default {@link CombatSystem}. It declares unit columns for the
 * hit points, the kill counts and the ready ticks of the weapon mounts ({@link #declareColumns}).
 * {@snippet :
 * builder.useSystem(CombatSystem.KEY, context -> new StandardCombatSystem.Builder().setSplashTargets(SplashTargets.ALL).build());
 *}
 * <p>
 * Hit points and the points of damage layers have {@link FixedPointUtils#FRACTION_BITS} fraction bits; table values are whole points. A unit can
 * attack only a target its owner detects ({@link VisibilitySystem#isDetected}), with the first mount of its type ({@link UnitProperties#WEAPONS})
 * whose weapon filter ({@link WeaponProperties#TARGETS}) and mount filter select the target's type and its owner's relation: an enemy
 * ({@link PlayerRelations#isEnemy}) unless a filter lists relations. A unit without type or owner is never a target. The range is the Euclidean
 * distance between the unit bounds ({@link Game#getUnitBounds()}), from the weapon's minimum range up to its maximum range after the
 * {@link Stat#WEAPON_RANGE} modifiers. A mount is ready again after the weapon's cooldown after the {@link Stat#WEAPON_COOLDOWN} modifiers, at
 * least one tick. A unit acquires the nearest unit it can attack within its target acquisition range after the
 * {@link Stat#TARGET_ACQUISITION_RANGE} modifiers ({@link #findTarget}). The modifiers are those of the content's {@link ContentRules}. A weapon
 * with a projectile launches it with the game's projectile system ({@link #fireWeapon}).
 * <p>
 * A weapon hit ({@link #dealWeaponDamage}) first asks the {@link #MISS} hooks whether it misses; a missed hit deals no damage. The damage is the
 * weapon damage after the {@link Stat#WEAPON_DAMAGE} modifiers times the damage factor. The damage layers of the hit unit's type
 * ({@link ContentRules#getDamageLayers}) absorb their parts in chain order ({@link DamageLayer#absorbDamage}); the armor ({@link Stat#ARMOR}) is
 * taken off the rest, down to {@code 0}; the {@link #DAMAGE_SCALE} hooks change the rest by the weapon's damage kind; a hit no layer absorbed any
 * of deals at least the minimum damage ({@link Builder#setMinimumDamage}). A unit whose hit points run out is removed
 * ({@link UnitLifecycle#remove} with {@link RemovalCause#DEATH}), and a living attacker counts the kill in its {@link #KILL_COUNT} column.
 * <p>
 * A weapon with a splash profile ({@link WeaponProperties#SPLASH}) hits every unit whose bounds lie within its outermost ring around the point
 * of the hit, with the share of the first ring that reaches the unit. The weapon's filter and the {@link SplashTargets} of the settings select
 * the units; the attacker is never hit. The target takes at least the share of the innermost ring and is hit first, then the other units in
 * spatial index order.
 * <p>
 * A spawned unit gets the hit points of its type after the {@link Stat#HIT_POINTS} modifiers and every damage layer of its type full
 * ({@link DamageLayer#getMaximumPoints}).
 * <p>
 * Determinism contract: the system draws no random value and allocates nothing after it is attached; the miss and damage scale hooks run in
 * registration order. Its state is in its unit columns, part of the unit pool's state hash.
 */
public final class StandardCombatSystem implements CombatSystem, UnitLifecycleListener {
    /**
     * The point that changes the damage of a weapon hit after armor by the weapon's damage kind ({@link HookComposition#CHAINED}). It runs only
     * for a weapon with a damage kind.
     */
    public static final @NotNull HookPoint<DamageScaleHook> DAMAGE_SCALE = HookPoint.of("combat.damage-scale", DamageScaleHook.class,
                                                                                        HookComposition.CHAINED);
    /**
     * The point that decides whether a hit misses its target ({@link HookComposition#FIRST_ANSWER}); without an answer the hit hits.
     */
    public static final @NotNull HookPoint<MissHook> MISS = HookPoint.of("combat.miss", MissHook.class, HookComposition.FIRST_ANSWER);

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
     * Builds {@link StandardCombatSystem} instances: which units a splash reaches and the minimum damage.
     */
    public static final class Builder {
        private @NotNull SplashTargets splashTargets;
        private int minimumDamage;

        /**
         * Creates a {@link Builder} instance with the neutral settings: the splash reaching the enemies of the attacker and no minimum damage.
         */
        public Builder() {
            this.splashTargets = SplashTargets.ENEMIES;
            this.minimumDamage = 0;
        }

        /**
         * Sets which units around a hit the splash reaches.
         *
         * @param splashTargets the splash targets
         * @return this instance for chaining
         */
        public @NotNull Builder setSplashTargets(@NotNull SplashTargets splashTargets) {
            this.splashTargets = splashTargets;

            return this;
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


    private final @NotNull SplashTargets splashTargets;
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

    private StandardCombatSystem(@NotNull Builder builder) {
        this.splashTargets = builder.splashTargets;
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
     * Resolves the mounts and filters of every unit type and the filter and splash profile of every weapon type, and binds the unit columns, the
     * hooks, the visibility system, the spatial index and the projectile system.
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
        this.weapons   = new CombatWeapons(game, tables, unitHealth, unitTargeting, this.splashTargets,
                                           units.getColumn(requireAttached(this.readyTicks)));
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
     * Returns the number of weapon mounts of a unit: the mounts of its type.
     *
     * @param unit the unit
     * @return the mount count, {@code 0} for a unit without type
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public int getMountCount(@NotNull Unit unit) {
        return requireAttached(this.weapons).getMountCount(unit);
    }

    /**
     * Returns the weapon of one mount of a unit.
     *
     * @param unit       the unit
     * @param mountIndex the mount index
     * @return the weapon, or {@code null} if the unit has no mount of the index
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public @Nullable WeaponType getWeapon(@NotNull Unit unit, int mountIndex) {
        return requireAttached(this.weapons).getWeapon(unit, mountIndex);
    }

    /**
     * Returns how many ticks a mount of a unit still needs before it is ready.
     *
     * @param unit       the unit
     * @param mountIndex the mount index
     * @return the remaining ticks, {@code 0} if the mount is ready
     * @throws IllegalArgumentException if the game has no ready tick of the mount index
     * @throws IllegalStateException    if the system is not attached
     */
    @Override
    public int getRemainingCooldown(@NotNull Unit unit, int mountIndex) {
        return requireAttached(this.weapons).getRemainingCooldown(unit, mountIndex);
    }


    /**
     * Called when a unit is spawned: it has its owner, type and position and is
     * {@link UnitLifecycleState#SPAWNED}; its pool columns hold their reset values.
     * <p>
     * Gives the unit the hit points of its type after its owner's {@link Stat#HIT_POINTS} modifiers and fills every damage layer of its type.
     *
     * @param unit the spawned unit
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void onSpawned(@NotNull Unit unit) {
        requireAttached(this.health).fill(unit);
    }

    /**
     * Checks whether a unit can attack a target at all: it has a weapon for the target and the target can be attacked.
     * <p>
     * The target must be another unit with hit points above {@code 0}, both units must have an owner, the unit's owner must detect the target
     * ({@link VisibilitySystem#isDetected}), and a mount of the unit must have filters that select the target and its owner's relation (an enemy
     * unless a filter lists the relations).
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
     * Returns the weapon mount a unit attacks a target with.
     * <p>
     * The mount is the first mount of the unit's type whose weapon filter and mount filter select the target's type.
     *
     * @param unit       the attacking unit
     * @param targetUnit the target unit
     * @return the mount index, or {@code -1} if the unit has no mount for the target or either unit has no type
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public int getTargetMount(@NotNull Unit unit, @NotNull Unit targetUnit) {
        return requireAttached(this.targeting).getTargetMount(unit, targetUnit);
    }

    /**
     * Finds the target a unit acquires on its own, for example a guarding unit or a unit that moves attacking.
     * <p>
     * The target is the nearest unit the unit can attack ({@link #canAttack}) within its target acquisition range after the
     * {@link Stat#TARGET_ACQUISITION_RANGE} modifiers, in world units, measured to the unit bounds of the game's spatial index; equally near units
     * go in index order ({@link SpatialIndex#findNearest}).
     *
     * @param unit the searching unit
     * @return the target, or {@code null} if no unit is in range or the unit has no type or owner
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public @Nullable Unit findTarget(@NotNull Unit unit) {
        return requireAttached(this.targeting).findTarget(unit);
    }

    /**
     * Keeps a unit after the target of its attack: it moves towards the target until the target is in range. The pursuit ends when the unit
     * arrives without reaching the target or another system takes the unit over.
     * <p>
     * The pursuit stops a unit that has the target in range ({@link MovementSystem#stop}) and makes it immovable
     * ({@link CollisionSystem#makeImmovable}); otherwise it moves the unit after the target ({@link MovementSystem#setTargetUnit}), which makes it
     * movable again. The pursuit ends for a unit that cannot move (top speed {@code 0}).
     *
     * @param unit       the attacking unit
     * @param targetUnit the target unit
     * @return {@code true} if the pursuit goes on, {@code false} if it ended
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public boolean pursueTarget(@NotNull Unit unit, @NotNull Unit targetUnit) {
        Game attachedGame = requireAttached(this.game);
        MovementSystem movement = attachedGame.getSystem(MovementSystem.KEY);

        if (this.isInRange(unit, targetUnit)) {
            movement.stop(unit);
            attachedGame.getSystem(CollisionSystem.KEY).makeImmovable(unit);

            return true;
        }

        if (movement.requireMotionState().getTopSpeed(unit) == 0) {
            return false;
        }

        movement.setTargetUnit(unit, targetUnit);

        return true;
    }

    /**
     * Fires the mount a unit attacks a target with if the mount is ready and the target can be attacked and is in range; the mount then waits
     * for its weapon's cooldown.
     * <p>
     * A weapon with a projectile launches it with the game's projectile system ({@link ProjectileSystem#launch}), which hits on arrival; a weapon
     * without one, or whose projectile is not launched, hits the target at once ({@link #dealWeaponDamage}).
     *
     * @param unit       the attacking unit
     * @param targetUnit the target unit
     * @return {@code true} if the weapon fired, {@code false} otherwise
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public boolean fireWeapon(@NotNull Unit unit, @NotNull Unit targetUnit) {
        return requireAttached(this.weapons).fireWeapon(unit, targetUnit);
    }

    /**
     * Fires one mount of a unit at a target if the mount is ready, its weapon selects the target, the target can be attacked and is within the
     * range of that weapon; the mount then waits for its weapon's cooldown.
     * <p>
     * The mount launches the weapon's projectile or hits at once, as {@link #fireWeapon(Unit, Unit)} does.
     *
     * @param unit       the attacking unit
     * @param mountIndex the mount index
     * @param targetUnit the target unit
     * @return {@code true} if the weapon fired, {@code false} otherwise, also for a mount index the unit does not have
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public boolean fireWeapon(@NotNull Unit unit, int mountIndex, @NotNull Unit targetUnit) {
        return requireAttached(this.weapons).fireWeapon(unit, mountIndex, targetUnit);
    }

    /**
     * Deals damage to a unit, ignoring armor and damage layers; a unit whose hit points run out dies.
     * <p>
     * The damage has {@link FixedPointUtils#FRACTION_BITS} fraction bits; a living attacker counts the kill, and a unit without hit points
     * takes none.
     *
     * @param targetUnit   the damaged unit
     * @param amount       the damage, in the implementation's fixed-point unit
     * @param attackerUnit the attacking unit, or {@code null} without attacker
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void dealDamage(@NotNull Unit targetUnit, int amount, @Nullable Unit attackerUnit) {
        requireAttached(this.health).dealDamage(targetUnit, amount, attackerUnit);
    }

    /**
     * Deals the damage of one hit of a weapon to a unit: the weapon's damage after the attacker's modifiers, reduced by the unit's damage layers
     * ({@link DamageLayer}) and armor by the rules of the implementation, then {@link #dealDamage}.
     * <p>
     * The hit applies the miss hooks, the weapon damage and factor, the splash share, the damage layers, armor, the damage scale hooks and
     * the minimum damage; without attacker the weapon's table damage counts. A splash weapon hits around the target's position.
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
     * With a target, the miss hooks decide first whether the hit misses. The hit then reaches the target alone, or with a splash weapon also
     * every unit around the point the splash reaches.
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
