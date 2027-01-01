package org.fogofwarlabs.sc4j.engine.combat;

import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.WeaponProperties;
import org.fogofwarlabs.sc4j.engine.content.table.TypeTable;
import org.fogofwarlabs.sc4j.engine.content.type.Stat;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.content.type.WeaponType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.event.EventChannel;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.PlayerRelations;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.rules.combat.TargetRelation;
import org.fogofwarlabs.sc4j.engine.rules.combat.WeaponMount;
import org.fogofwarlabs.sc4j.engine.spatial.SpatialIndex;
import org.fogofwarlabs.sc4j.engine.spatial.UnitBounds;
import org.fogofwarlabs.sc4j.engine.spatial.UnitFilter;
import org.fogofwarlabs.sc4j.engine.spatial.UnitList;
import org.fogofwarlabs.sc4j.engine.visibility.VisibilitySystem;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Decides what units may attack: the targeting role of {@link StandardCombatSystem}. A picked target needs a mount whose filters select its type
 * and detection by the visibility system; a target a unit acquires on its own also needs a mount whose filters select the relation of its owner
 * (enemies unless a filter lists relations) and must be visible to the unit's owner. Ranges are measured between the unit bounds, the nearest
 * target is searched in the spatial index.
 */
final class CombatTargeting implements Targeting {
    private final @NotNull CombatTables tables;
    private final @NotNull CombatHealth health;

    private final @NotNull PlayerRelations relations;
    private final @NotNull UnitBounds bounds;
    private final @NotNull VisibilitySystem visibility;
    private final @NotNull SpatialIndex spatialIndex;
    private final @NotNull IntColumn targetAcquisitionRanges;
    private final @NotNull EventChannel<WeaponRangingEvent> ranging;

    private final @NotNull UnitList candidates;
    private final @NotNull UnitFilter candidateFilter;
    private @Nullable Unit searchingUnit;

    /**
     * Creates a {@link CombatTargeting} instance for a game whose systems exist.
     *
     * @param game   the game
     * @param tables the content of the combat
     * @param health the health of the units
     * @throws IllegalStateException if the game has no visibility system or no spatial index
     */
    CombatTargeting(@NotNull Game game, @NotNull CombatTables tables, @NotNull CombatHealth health) {
        this.tables = tables;
        this.health = health;

        this.relations               = game.getRelations();
        this.bounds                  = game.getUnitBounds();
        this.visibility              = game.getSystem(VisibilitySystem.KEY);
        this.spatialIndex            = game.getSystem(SpatialIndex.KEY);
        this.targetAcquisitionRanges = tables.getUnitTable().getColumn(UnitProperties.TARGET_ACQUISITION_RANGE);
        this.ranging                 = game.getEvents().getChannel(WeaponRangingEvent.TYPE);

        this.candidates      = new UnitList(Math.max(1, game.getPool(Unit.KIND).getCapacity()));
        this.candidateFilter = this::isTargetCandidate;
        this.searchingUnit   = null;

        game.getPool(Unit.KIND).addCapacityListener(this::followUnitCapacity);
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
     */
    @Override
    public boolean canAttack(@NotNull Unit unit, @Nullable Unit targetUnit) {
        if (targetUnit == null || targetUnit == unit || this.health.getHitPoints(targetUnit) <= 0) {
            return false;
        }

        Player owner = unit.findOwner();

        if (owner == null || targetUnit.findOwner() == null) {
            return false;
        }

        if (unit.isInGame() && !unit.isInWorld() || targetUnit.isInGame() && !targetUnit.isInWorld()) {
            return false;
        }

        if (!this.visibility.isDetected(owner, targetUnit)) {
            return false;
        }

        return this.findTargetMountIndex(unit, targetUnit) != CombatTables.NO_MOUNT;
    }

    /**
     * Checks whether a target is within the range of the weapon a unit would use against it.
     *
     * @param unit       the attacking unit
     * @param targetUnit the target unit
     * @return {@code true} if the target is in range, {@code false} otherwise
     */
    @Override
    public boolean isInRange(@NotNull Unit unit, @NotNull Unit targetUnit) {
        int mountIndex = this.findTargetMountIndex(unit, targetUnit);

        if (mountIndex == CombatTables.NO_MOUNT) {
            return false;
        }

        return this.isInRange(unit, targetUnit, this.tables.getWeapon(this.tables.getTypeIndex(unit), mountIndex));
    }

    /**
     * Checks whether a target is within the range of a weapon of a unit: the Euclidean distance between the unit bounds from the weapon's
     * minimum range up to its maximum range after the owner's {@link Stat#WEAPON_RANGE} modifiers and the listeners of {@link WeaponRangingEvent}.
     *
     * @param unit       the attacking unit
     * @param targetUnit the target unit
     * @param weapon     the weapon
     * @return {@code true} if the target is in range, {@code false} otherwise
     */
    boolean isInRange(@NotNull Unit unit, @NotNull Unit targetUnit, @NotNull WeaponType weapon) {
        TypeTable<WeaponType> weaponTable = this.tables.getWeaponTable();
        long minimumRange = weaponTable.get(WeaponProperties.MINIMUM_RANGE, weapon);
        int maximumRange = weaponTable.get(WeaponProperties.MAXIMUM_RANGE, weapon);
        Player owner = unit.findOwner();

        if (owner != null) {
            maximumRange = this.tables.getWeaponStat(Stat.WEAPON_RANGE, owner, weapon, unit, maximumRange);
        }

        EventChannel<WeaponRangingEvent> channel = this.ranging;

        if (channel.isListened()) {
            WeaponRangingEvent event = channel.prepare();

            event.reset(unit, weapon, targetUnit, maximumRange);
            channel.publish(event);
            maximumRange = event.getRange();
        }

        long distanceSquared = this.getDistanceSquared(unit, targetUnit);

        return distanceSquared >= minimumRange * minimumRange && distanceSquared <= (long) maximumRange * maximumRange;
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
     */
    @Override
    public @Nullable WeaponMount findTargetMount(@NotNull Unit unit, @NotNull Unit targetUnit) {
        int mountIndex = this.findTargetMountIndex(unit, targetUnit);

        return mountIndex != CombatTables.NO_MOUNT ? this.tables.getMounts(this.tables.getTypeIndex(unit)).get(mountIndex) : null;
    }

    /**
     * Finds the target a unit acquires on its own, for example a guarding unit or a unit that moves attacking.
     * <p>
     * The target is the nearest unit the unit can attack ({@link #canAttack}) that its owner sees ({@link VisibilitySystem#isUnitVisible}) and that
     * a mount selects with the relation of its owner (an enemy unless a filter lists the relations). The distance between the unit bounds must lie
     * between the minimum range of that mount's weapon and the unit's target acquisition range after the {@link Stat#TARGET_ACQUISITION_RANGE}
     * modifiers, in world units; equally near units go in spatial index order.
     *
     * @param unit the searching unit
     * @return the target, or {@code null} if no unit is in range, the unit has no type or owner or it is in the game off the map
     */
    @Override
    public @Nullable Unit findTarget(@NotNull Unit unit) {
        UnitType type = unit.findType();
        Player owner = unit.findOwner();
        int typeIndex = this.tables.getTypeIndex(unit);

        if (type == null || owner == null || typeIndex == TypeRegistry.NO_INDEX || unit.isInGame() && !unit.isInWorld()) {
            return null;
        }

        int range = this.tables.getUnitStat(Stat.TARGET_ACQUISITION_RANGE, owner, type, unit, this.targetAcquisitionRanges.get(typeIndex));
        UnitList found = this.candidates;

        this.searchingUnit = unit;

        try {
            this.spatialIndex.findInRectangle(this.bounds.getLeft(unit) - range, this.bounds.getTop(unit) - range,
                                              this.bounds.getRight(unit) + range, this.bounds.getBottom(unit) + range, this.candidateFilter, found);
        } finally {
            this.searchingUnit = null;
        }

        long rangeSquared = (long) range * range;
        Unit nearest = null;
        long nearestDistanceSquared = Long.MAX_VALUE;

        for (int index = 0; index < found.size(); index++) {
            Unit candidate = found.get(index);
            long distanceSquared = this.getDistanceSquared(unit, candidate);

            if (distanceSquared > rangeSquared || distanceSquared >= nearestDistanceSquared) {
                continue;
            }

            int mountIndex = this.findAcquisitionMountIndex(unit, candidate);
            long minimumRange = this.tables.getWeaponTable().get(WeaponProperties.MINIMUM_RANGE, this.tables.getWeapon(typeIndex, mountIndex));

            if (distanceSquared >= minimumRange * minimumRange) {
                nearest                = candidate;
                nearestDistanceSquared = distanceSquared;
            }
        }

        return nearest;
    }

    /**
     * Checks whether the owner of a unit treats the owner of another unit as an enemy; a unit without owner is nobody's enemy.
     *
     * @param unit      the unit
     * @param otherUnit the other unit
     * @return {@code true} if the unit's owner treats the other's owner as an enemy, {@code false} otherwise
     */
    boolean isEnemy(@NotNull Unit unit, @NotNull Unit otherUnit) {
        Player owner = unit.findOwner();
        Player otherOwner = otherUnit.findOwner();

        return owner != null && otherOwner != null && this.relations.isEnemy(owner, otherOwner);
    }

    /**
     * Finds the index of the mount a unit attacks a target with ({@link #findTargetMount}).
     *
     * @param unit       the attacking unit
     * @param targetUnit the target unit
     * @return the mount index, or {@link CombatTables#NO_MOUNT} if the unit has no mount for the target or either unit has no type
     */
    int findTargetMountIndex(@NotNull Unit unit, @NotNull Unit targetUnit) {
        int typeIndex = this.tables.getTypeIndex(unit);
        int targetTypeIndex = this.tables.getTypeIndex(targetUnit);

        if (typeIndex == TypeRegistry.NO_INDEX || targetTypeIndex == TypeRegistry.NO_INDEX) {
            return CombatTables.NO_MOUNT;
        }

        return this.tables.findTargetMount(typeIndex, targetTypeIndex, TargetRelation.of(this.relations, unit.findOwner(), targetUnit.findOwner()));
    }

    /**
     * Finds the index of the mount a unit acquires a target with on its own: the first mount whose filters select the target's type and the
     * relation of its owner.
     */
    private int findAcquisitionMountIndex(@NotNull Unit unit, @NotNull Unit targetUnit) {
        int typeIndex = this.tables.getTypeIndex(unit);
        int targetTypeIndex = this.tables.getTypeIndex(targetUnit);
        TargetRelation relation = TargetRelation.of(this.relations, unit.findOwner(), targetUnit.findOwner());

        if (typeIndex == TypeRegistry.NO_INDEX || targetTypeIndex == TypeRegistry.NO_INDEX || relation == null) {
            return CombatTables.NO_MOUNT;
        }

        return this.tables.findAcquisitionMount(typeIndex, targetTypeIndex, relation);
    }

    /**
     * Returns the squared Euclidean distance between the bounds of two units, {@code 0} for overlapping bounds.
     */
    private long getDistanceSquared(@NotNull Unit unit, @NotNull Unit otherUnit) {
        long distanceX = Math.max(0L, Math.max((long) this.bounds.getLeft(otherUnit) - this.bounds.getRight(unit),
                                               (long) this.bounds.getLeft(unit) - this.bounds.getRight(otherUnit)));
        long distanceY = Math.max(0L, Math.max((long) this.bounds.getTop(otherUnit) - this.bounds.getBottom(unit),
                                               (long) this.bounds.getTop(unit) - this.bounds.getBottom(otherUnit)));

        return distanceX * distanceX + distanceY * distanceY;
    }

    private boolean isTargetCandidate(@NotNull Unit candidate) {
        Unit unit = this.searchingUnit;

        if (unit == null || !this.canAttack(unit, candidate) || this.findAcquisitionMountIndex(unit, candidate) == CombatTables.NO_MOUNT) {
            return false;
        }

        Player owner = unit.findOwner();

        return owner != null && this.visibility.isUnitVisible(owner, candidate);
    }

    /**
     * Raises the capacity of the candidate list to the capacity of the unit pool.
     */
    private void followUnitCapacity(@NotNull EntityPool<?> pool, int previousCapacity) {
        this.candidates.ensureCapacity(pool.getCapacity());
    }
}
