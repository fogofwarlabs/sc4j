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
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.PlayerRelations;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.rules.combat.TargetRelation;
import org.fogofwarlabs.sc4j.engine.spatial.SpatialIndex;
import org.fogofwarlabs.sc4j.engine.spatial.UnitBounds;
import org.fogofwarlabs.sc4j.engine.spatial.UnitFilter;
import org.fogofwarlabs.sc4j.engine.visibility.VisibilitySystem;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Decides what the units of the standard combat may attack, the targeting role of {@link StandardCombatSystem}: enemies by the player relations,
 * detection by the visibility system, the first mount whose filters select the target, the range between the unit bounds and the nearest
 * target through the spatial index. The rules are those of {@link StandardCombatSystem}.
 */
final class CombatTargeting implements Targeting {
    private final @NotNull CombatTables tables;
    private final @NotNull CombatHealth health;

    private final @NotNull PlayerRelations relations;
    private final @NotNull UnitBounds bounds;
    private final @NotNull VisibilitySystem visibility;
    private final @NotNull SpatialIndex spatialIndex;
    private final @NotNull IntColumn targetAcquisitionRanges;

    private final @NotNull UnitFilter targetFilter;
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

        this.targetFilter  = this::isTargetCandidate;
        this.searchingUnit = null;
    }

    /**
     * Checks whether a unit can attack a target at all: it has a weapon for the target and the target can be attacked.
     * <p>
     * The standard rule needs another living unit of an owner the owner detects ({@link VisibilitySystem#isDetected}) and a mount of the unit whose
     * filters select the target and its owner's relation (an enemy unless a filter lists the relations).
     *
     * @param unit       the attacking unit
     * @param targetUnit the target unit, or {@code null} for none
     * @return {@code true} if the unit can attack the target, {@code false} otherwise or without target
     */
    @Override
    public boolean canAttack(@NotNull Unit unit, @Nullable Unit targetUnit) {
        if (targetUnit == null || targetUnit == unit || this.health.getHitPoints(targetUnit) <= 0 || this.getRelation(unit, targetUnit) == null) {
            return false;
        }

        Player owner = unit.getOwner();

        if (owner != null && !this.visibility.isDetected(owner, targetUnit)) {
            return false;
        }

        return this.getTargetMount(unit, targetUnit) != CombatTables.NO_MOUNT;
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
        int mountIndex = this.getTargetMount(unit, targetUnit);

        if (mountIndex == CombatTables.NO_MOUNT) {
            return false;
        }

        return this.isInRange(unit, targetUnit, this.tables.getWeapon(this.tables.getTypeIndex(unit), mountIndex));
    }

    /**
     * Checks whether a target is within the range of a weapon of a unit: the Euclidean distance between the unit bounds from the weapon's
     * minimum range up to its maximum range after the owner's {@link Stat#WEAPON_RANGE} modifiers.
     *
     * @param unit       the attacking unit
     * @param targetUnit the target unit
     * @param weapon     the weapon
     * @return {@code true} if the target is in range, {@code false} otherwise
     */
    boolean isInRange(@NotNull Unit unit, @NotNull Unit targetUnit, @NotNull WeaponType weapon) {
        TypeTable<WeaponType> weaponTable = this.tables.getWeaponTable();
        long minimumRange = weaponTable.get(WeaponProperties.MINIMUM_RANGE, weapon);
        long maximumRange = weaponTable.get(WeaponProperties.MAXIMUM_RANGE, weapon);
        Player owner = unit.getOwner();

        if (owner != null) {
            maximumRange = this.tables.getWeaponStat(Stat.WEAPON_RANGE, owner, weapon, unit, (int) maximumRange);
        }

        long distanceX = Math.max(0L, Math.max((long) this.bounds.getLeft(targetUnit) - this.bounds.getRight(unit),
                                               (long) this.bounds.getLeft(unit) - this.bounds.getRight(targetUnit)));
        long distanceY = Math.max(0L, Math.max((long) this.bounds.getTop(targetUnit) - this.bounds.getBottom(unit),
                                               (long) this.bounds.getTop(unit) - this.bounds.getBottom(targetUnit)));
        long distanceSquare = distanceX * distanceX + distanceY * distanceY;

        return distanceSquare >= minimumRange * minimumRange && distanceSquare <= maximumRange * maximumRange;
    }

    /**
     * Returns the weapon mount a unit attacks a target with.
     * <p>
     * The standard mount is the first mount of the unit's type whose weapon filter and mount filter select the target's type.
     *
     * @param unit       the attacking unit
     * @param targetUnit the target unit
     * @return the mount index, or {@code -1} if the unit has no mount for the target or either unit has no type
     */
    @Override
    public int getTargetMount(@NotNull Unit unit, @NotNull Unit targetUnit) {
        int typeIndex = this.tables.getTypeIndex(unit);
        int targetTypeIndex = this.tables.getTypeIndex(targetUnit);
        TargetRelation relation = this.getRelation(unit, targetUnit);

        if (typeIndex == TypeRegistry.NO_INDEX || targetTypeIndex == TypeRegistry.NO_INDEX || relation == null) {
            return CombatTables.NO_MOUNT;
        }

        return this.tables.findTargetMount(typeIndex, targetTypeIndex, relation);
    }

    /**
     * Finds the target a unit acquires on its own, for example a guarding unit or a unit that moves attacking.
     * <p>
     * The standard target is the nearest unit the unit can attack ({@link #canAttack}) within its target acquisition range after the
     * {@link Stat#TARGET_ACQUISITION_RANGE} modifiers, in world units, measured to the unit bounds of the game's spatial index; equally near units
     * go in index order ({@link SpatialIndex#findNearest}).
     *
     * @param unit the searching unit
     * @return the target, or {@code null} if no unit is in range or the unit has no type or owner
     */
    @Override
    public @Nullable Unit findTarget(@NotNull Unit unit) {
        UnitType type = unit.getType();
        Player owner = unit.getOwner();
        int typeIndex = this.tables.getTypeIndex(unit);

        if (type == null || owner == null || typeIndex == TypeRegistry.NO_INDEX) {
            return null;
        }

        int range = this.tables.getUnitStat(Stat.TARGET_ACQUISITION_RANGE, owner, type, unit, this.targetAcquisitionRanges.get(typeIndex));

        this.searchingUnit = unit;

        try {
            return this.spatialIndex.findNearest(unit.getPositionX(), unit.getPositionY(), range, this.targetFilter);
        } finally {
            this.searchingUnit = null;
        }
    }

    /**
     * Checks whether the owner of a unit treats the owner of another unit as an enemy; a unit without owner is nobody's enemy.
     *
     * @param unit      the unit
     * @param otherUnit the other unit
     * @return {@code true} if the unit's owner treats the other's owner as an enemy, {@code false} otherwise
     */
    boolean isEnemy(@NotNull Unit unit, @NotNull Unit otherUnit) {
        Player owner = unit.getOwner();
        Player otherOwner = otherUnit.getOwner();

        return owner != null && otherOwner != null && this.relations.isEnemy(owner, otherOwner);
    }

    /**
     * Returns how the owner of a target stands to the owner of a unit.
     *
     * @param unit       the unit
     * @param targetUnit the target unit
     * @return the relation, or {@code null} if either unit has no owner
     */
    @Nullable TargetRelation getRelation(@NotNull Unit unit, @NotNull Unit targetUnit) {
        return TargetRelation.of(this.relations, unit.getOwner(), targetUnit.getOwner());
    }

    private boolean isTargetCandidate(@NotNull Unit candidate) {
        Unit unit = this.searchingUnit;

        return unit != null && this.canAttack(unit, candidate);
    }
}
