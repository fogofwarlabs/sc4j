package org.fogofwarlabs.sc4j.engine.combat;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.content.definition.WeaponProperties;
import org.fogofwarlabs.sc4j.engine.content.table.TypeTable;
import org.fogofwarlabs.sc4j.engine.content.type.Stat;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.WeaponType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.tick.GameClock;
import org.fogofwarlabs.sc4j.engine.hook.HookList;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.projectile.ProjectileSystem;
import org.fogofwarlabs.sc4j.engine.rules.combat.SplashProfile;
import org.fogofwarlabs.sc4j.engine.rules.combat.TargetRelation;
import org.fogofwarlabs.sc4j.engine.spatial.SpatialIndex;
import org.fogofwarlabs.sc4j.engine.spatial.UnitBounds;
import org.fogofwarlabs.sc4j.engine.spatial.UnitFilter;
import org.fogofwarlabs.sc4j.engine.spatial.UnitList;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Fires the weapon mounts of the units of the standard combat, the weapon role of {@link StandardCombatSystem}: the mounts of a unit's type,
 * the ready tick of each mount in one unit column of the combat system, the fire of a mount through the projectile system or at once, the miss
 * hooks and the splash around a hit. The rules are those of {@link StandardCombatSystem}. The list of the units a splash reaches holds every unit
 * of the unit pool and follows its growth.
 */
final class CombatWeapons implements WeaponFire {
    /**
     * The smallest number of ticks between two shots of a weapon.
     */
    private static final int MINIMUM_COOLDOWN = 1;

    private final @NotNull CombatTables tables;
    private final @NotNull CombatHealth health;
    private final @NotNull CombatTargeting targeting;
    private final @NotNull SplashTargets splashTargets;

    private final @NotNull GameClock clock;
    private final @NotNull IntColumn readyTicks;

    private final @NotNull HookList<MissHook> missHooks;
    private final @NotNull ProjectileSystem projectiles;
    private final @NotNull SpatialIndex spatialIndex;
    private final @NotNull UnitBounds bounds;

    private final @NotNull UnitList splashUnits;
    private final @NotNull UnitFilter splashFilter;

    private int splashWeaponIndex;
    private @Nullable Unit splashAttacker;
    private @Nullable Unit splashTarget;
    private int splashX;
    private int splashY;
    private long splashRadiusSquared;

    /**
     * Creates a {@link CombatWeapons} instance for a game whose systems exist.
     *
     * @param game          the game
     * @param tables        the content of the combat
     * @param health        the health of the units
     * @param targeting     the targeting of the combat
     * @param splashTargets which units around a hit the splash reaches
     * @param readyTicks    the unit column of the ready tick of every mount, one value per mount index
     * @throws IllegalStateException if the game has no spatial index
     */
    CombatWeapons(@NotNull Game game, @NotNull CombatTables tables, @NotNull CombatHealth health, @NotNull CombatTargeting targeting,
                  @NotNull SplashTargets splashTargets, @NotNull IntColumn readyTicks) {
        this.tables        = tables;
        this.health        = health;
        this.targeting     = targeting;
        this.splashTargets = splashTargets;

        this.clock      = game.getClock();
        this.readyTicks = readyTicks;

        this.missHooks    = game.getHooks(StandardCombatSystem.MISS);
        this.projectiles  = game.getSystem(ProjectileSystem.KEY);
        this.spatialIndex = game.getSystem(SpatialIndex.KEY);
        this.bounds       = game.getUnitBounds();

        this.splashUnits  = new UnitList(Math.max(1, game.getPool(Unit.KIND).getCapacity()));
        this.splashFilter = this::isSplashCandidate;

        this.splashWeaponIndex   = TypeRegistry.NO_INDEX;
        this.splashAttacker      = null;
        this.splashTarget        = null;
        this.splashX             = 0;
        this.splashY             = 0;
        this.splashRadiusSquared = 0L;

        game.getPool(Unit.KIND).addCapacityListener(this::followUnitCapacity);
    }

    /**
     * Returns the number of weapon mounts of a unit: the mounts of its type.
     *
     * @param unit the unit
     * @return the mount count, {@code 0} for a unit without type
     */
    @Override
    public int getMountCount(@NotNull Unit unit) {
        int typeIndex = this.tables.getTypeIndex(unit);

        return typeIndex != TypeRegistry.NO_INDEX ? this.tables.getMountCount(typeIndex) : 0;
    }

    /**
     * Returns the weapon of one mount of a unit.
     *
     * @param unit       the unit
     * @param mountIndex the mount index
     * @return the weapon, or {@code null} if the unit has no mount of the index
     */
    @Override
    public @Nullable WeaponType getWeapon(@NotNull Unit unit, int mountIndex) {
        int typeIndex = this.tables.getTypeIndex(unit);

        if (typeIndex == TypeRegistry.NO_INDEX || mountIndex < 0 || mountIndex >= this.tables.getMountCount(typeIndex)) {
            return null;
        }

        return this.tables.getWeapon(typeIndex, mountIndex);
    }

    /**
     * Returns how many ticks a mount of a unit still needs before it is ready.
     *
     * @param unit       the unit
     * @param mountIndex the mount index
     * @return the remaining ticks, {@code 0} if the mount is ready
     * @throws IllegalArgumentException if the game has no ready tick of the mount index
     */
    @Override
    public int getRemainingCooldown(@NotNull Unit unit, int mountIndex) {
        return Math.max(0, this.readyTicks.get(unit.getIndex(), this.checkMountIndex(mountIndex)) - this.clock.getGameTime());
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
     */
    @Override
    public boolean fireWeapon(@NotNull Unit unit, @NotNull Unit targetUnit) {
        return this.fireWeapon(unit, this.targeting.getTargetMount(unit, targetUnit), targetUnit);
    }

    /**
     * Fires one mount of a unit at a target if the mount is ready, its weapon selects the target, the target can be attacked and is within the
     * range of that weapon; the mount then waits for its weapon's cooldown. An animation program that names its mount fires this way.
     * <p>
     * The standard fire launches the weapon's projectile or hits at once, as {@link #fireWeapon(Unit, Unit)} does; the mount is ready again after
     * the weapon's cooldown after the {@link Stat#WEAPON_COOLDOWN} modifiers, at least one tick.
     *
     * @param unit       the attacking unit
     * @param mountIndex the mount index
     * @param targetUnit the target unit
     * @return {@code true} if the weapon fired, {@code false} otherwise, also for a mount index the unit does not have
     */
    @Override
    public boolean fireWeapon(@NotNull Unit unit, int mountIndex, @NotNull Unit targetUnit) {
        int typeIndex = this.tables.getTypeIndex(unit);
        int targetTypeIndex = this.tables.getTypeIndex(targetUnit);

        if (typeIndex == TypeRegistry.NO_INDEX || targetTypeIndex == TypeRegistry.NO_INDEX ||
            mountIndex < 0 || mountIndex >= this.tables.getMountCount(typeIndex)) {
            return false;
        }

        WeaponType weapon = this.tables.getWeapon(typeIndex, mountIndex);
        TargetRelation relation = this.targeting.getRelation(unit, targetUnit);

        if (relation == null || !this.tables.isMountTarget(typeIndex, mountIndex, targetTypeIndex, relation) ||
            !this.targeting.canAttack(unit, targetUnit) || !this.targeting.isInRange(unit, targetUnit, weapon) ||
            this.getRemainingCooldown(unit, mountIndex) != 0) {
            return false;
        }

        TypeTable<WeaponType> weaponTable = this.tables.getWeaponTable();
        Player owner = unit.getOwner();
        int cooldown = weaponTable.get(WeaponProperties.COOLDOWN, weapon);

        if (owner != null) {
            cooldown = this.tables.getWeaponStat(Stat.WEAPON_COOLDOWN, owner, weapon, unit, cooldown);
        }

        this.readyTicks.set(unit.getIndex(), mountIndex, this.clock.getGameTime() + Math.max(MINIMUM_COOLDOWN, cooldown));

        if (weaponTable.get(WeaponProperties.PROJECTILE, weapon) == null || !this.projectiles.launch(weapon, unit, targetUnit)) {
            this.dealWeaponDamage(weapon, unit, targetUnit);
        }

        return true;
    }

    /**
     * Deals the damage of one hit of a weapon to a unit, as {@link #dealWeaponDamageAt} does at the unit's position.
     *
     * @param weapon       the weapon
     * @param attackerUnit the attacking unit, or {@code null} if it no longer lives
     * @param targetUnit   the hit unit
     */
    void dealWeaponDamage(@NotNull WeaponType weapon, @Nullable Unit attackerUnit, @NotNull Unit targetUnit) {
        this.dealWeaponDamageAt(weapon, attackerUnit, targetUnit, targetUnit.getPositionX(), targetUnit.getPositionY());
    }

    /**
     * Deals the damage of one hit of a weapon at a point: a hit the miss hooks miss deals nothing; otherwise the target alone takes the whole
     * damage, or with a splash weapon the target takes at least the share of the innermost ring and every other unit around the point the
     * splash reaches takes the share of the first ring that reaches its bounds.
     *
     * @param weapon       the weapon
     * @param attackerUnit the attacking unit, or {@code null} if it no longer lives
     * @param targetUnit   the unit hit at the point, or {@code null} if the hit lands on no unit
     * @param x            the x coordinate of the point
     * @param y            the y coordinate of the point
     */
    void dealWeaponDamageAt(@NotNull WeaponType weapon, @Nullable Unit attackerUnit, @Nullable Unit targetUnit, int x, int y) {
        if (targetUnit != null && this.isMiss(weapon, attackerUnit, targetUnit)) {
            return;
        }

        int weaponIndex = this.tables.getWeaponIndex(weapon);
        SplashProfile splash = this.tables.getSplashProfile(weaponIndex);

        if (splash.isEmpty()) {
            if (targetUnit != null) {
                this.health.dealHit(weapon, attackerUnit, targetUnit, CombatHealth.PERCENT);
            }

            return;
        }

        UnitList found = this.collectSplashUnits(weaponIndex, attackerUnit, targetUnit, x, y, splash.getOuterRadius());

        if (targetUnit != null) {
            int share = splash.getPercentAt(this.getDistanceSquared(targetUnit, x, y));

            this.health.dealHit(weapon, attackerUnit, targetUnit, Math.max(share, splash.getPercent(0)));
        }

        for (int index = 0; index < found.size(); index++) {
            Unit unit = found.get(index);

            this.health.dealHit(weapon, attackerUnit, unit, splash.getPercentAt(this.getDistanceSquared(unit, x, y)));
        }
    }

    /**
     * Collects the units other than the target that a splash around a point reaches, through the spatial index in its order: the units whose
     * bounds lie within the outer radius of the point and that the weapon's filter and the splash targets select.
     */
    private @NotNull UnitList collectSplashUnits(int weaponIndex, @Nullable Unit attackerUnit, @Nullable Unit targetUnit,
                                                 int x, int y, int outerRadius) {
        this.splashWeaponIndex   = weaponIndex;
        this.splashAttacker      = attackerUnit;
        this.splashTarget        = targetUnit;
        this.splashX             = x;
        this.splashY             = y;
        this.splashRadiusSquared = (long) outerRadius * outerRadius;

        try {
            this.spatialIndex.findInRectangle(x - outerRadius, y - outerRadius, x + outerRadius, y + outerRadius,
                                              this.splashFilter, this.splashUnits);
        } finally {
            this.splashAttacker = null;
            this.splashTarget   = null;
        }

        return this.splashUnits;
    }

    private boolean isSplashCandidate(@NotNull Unit unit) {
        int typeIndex = this.tables.getTypeIndex(unit);
        Unit attackerUnit = this.splashAttacker;

        if (unit == this.splashTarget || unit == attackerUnit || this.health.getHitPoints(unit) <= 0 || typeIndex == TypeRegistry.NO_INDEX) {
            return false;
        }

        if (this.getDistanceSquared(unit, this.splashX, this.splashY) > this.splashRadiusSquared ||
            !this.tables.isWeaponTarget(this.splashWeaponIndex, typeIndex)) {
            return false;
        }

        return this.splashTargets == SplashTargets.ALL || attackerUnit == null || this.targeting.isEnemy(attackerUnit, unit);
    }

    /**
     * Returns the squared Euclidean distance between a point and the bounds of a unit, {@code 0} for a point within them.
     */
    private long getDistanceSquared(@NotNull Unit unit, int x, int y) {
        long distanceX = Math.max(0L, Math.max((long) this.bounds.getLeft(unit) - x, (long) x - this.bounds.getRight(unit)));
        long distanceY = Math.max(0L, Math.max((long) this.bounds.getTop(unit) - y, (long) y - this.bounds.getBottom(unit)));

        return distanceX * distanceX + distanceY * distanceY;
    }

    private boolean isMiss(@NotNull WeaponType weapon, @Nullable Unit attackerUnit, @NotNull Unit targetUnit) {
        for (int index = 0; index < this.missHooks.size(); index++) {
            MissAnswer answer = this.missHooks.get(index).answerMiss(weapon, attackerUnit, targetUnit);

            if (answer != MissAnswer.NONE) {
                return answer == MissAnswer.MISS;
            }
        }

        return false;
    }

    /**
     * Raises the capacity of the splash list to the capacity of the unit pool after it changed.
     */
    private void followUnitCapacity(@NotNull EntityPool<?> pool, int previousCapacity) {
        this.splashUnits.ensureCapacity(pool.getCapacity());
    }

    private int checkMountIndex(int mountIndex) {
        if (mountIndex < 0 || mountIndex >= this.tables.getMaximumMountCount()) {
            throw Exceptions.newIllegalArgumentException("The game has no ready tick of the mount {0}.", mountIndex);
        }

        return mountIndex;
    }
}
