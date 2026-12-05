package org.fogofwarlabs.sc4j.engine.combat;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.column.ValueColumn;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.WeaponProperties;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentDefinition;
import org.fogofwarlabs.sc4j.engine.content.table.GameContent;
import org.fogofwarlabs.sc4j.engine.content.table.TypeTable;
import org.fogofwarlabs.sc4j.engine.content.type.Stat;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.content.type.WeaponType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.rules.ContentRules;
import org.fogofwarlabs.sc4j.engine.rules.combat.SplashProfile;
import org.fogofwarlabs.sc4j.engine.rules.combat.TargetFilter;
import org.fogofwarlabs.sc4j.engine.rules.combat.TargetRelation;
import org.fogofwarlabs.sc4j.engine.rules.combat.WeaponMount;
import org.fogofwarlabs.sc4j.engine.rules.modifier.StatQuery;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Holds what the standard combat reads from the content of one game: the weapon mounts of every unit type with their filters, the filter and the
 * splash profile of every weapon type, the unit and weapon tables, and the stat modifiers of the content. The mounts, filters and splash profiles
 * are per-game values of the game's tables; they are resolved when the combat is attached and again when one of their columns was written since
 * (a game changes them during the game), which a reader checks by three write counts. The targeting, the weapons and the unit health of the
 * standard combat share it.
 * <p>
 * A game may change the mounts of a unit type up to the largest mount count of the content's definitions, the width of the cooldown column.
 */
final class CombatTables {
    /**
     * The mount index of a unit that has no mount for a target.
     */
    static final int NO_MOUNT = -1;

    /**
     * Returns the largest number of weapon mounts of a unit type of a content.
     *
     * @param definition the content definition
     * @return the mount count, {@code 0} for a content without armed unit types
     */
    static int findMountCount(@NotNull ContentDefinition definition) {
        TypeRegistry<UnitType> unitRegistry = definition.getTypes(UnitType.KIND);
        int mountCount = 0;

        for (int typeIndex = 0; typeIndex < unitRegistry.getCount(); typeIndex++) {
            List<WeaponMount> mounts = definition.getDefinition(UnitType.KIND, typeIndex).get(UnitProperties.WEAPONS);

            mountCount = Math.max(mountCount, mounts != null ? mounts.size() : 0);
        }

        return mountCount;
    }


    private final @NotNull ContentDefinition definition;
    private final @NotNull ContentRules rules;
    private final @NotNull TypeRegistry<UnitType> unitTypes;
    private final @NotNull TypeRegistry<WeaponType> weaponTypes;

    private final @NotNull TypeTable<UnitType> unitTable;
    private final @NotNull TypeTable<WeaponType> weaponTable;
    private final @NotNull IntColumn layers;
    private final @NotNull IntColumn tags;

    private final @NotNull WeaponType @NotNull [] @NotNull [] mountWeapons;
    private final TargetFilter.@Nullable Resolved @NotNull [] @NotNull [] mountFilters;
    private final TargetFilter.@NotNull Resolved @NotNull [] weaponFilters;
    private final @NotNull SplashProfile @NotNull [] splashProfiles;

    private final int maximumMountCount;

    private final @NotNull ValueColumn<List<WeaponMount>> mountColumn;
    private final @NotNull ValueColumn<TargetFilter> filterColumn;
    private final @NotNull ValueColumn<SplashProfile> splashColumn;

    private final @NotNull StatQuery<UnitType> unitQuery;
    private final @NotNull StatQuery<WeaponType> weaponQuery;

    private long mountWriteCount;
    private long filterWriteCount;
    private long splashWriteCount;

    /**
     * Creates a {@link CombatTables} instance over the content of a game.
     *
     * @param game the game
     * @throws IllegalArgumentException if a mount names a weapon or a filter names a type that is not registered
     */
    CombatTables(@NotNull Game game) {
        GameContent content = game.getContent();
        ContentDefinition definition = content.getDefinition();

        this.definition  = definition;
        this.rules       = definition.getRules();
        this.unitTypes   = definition.getTypes(UnitType.KIND);
        this.weaponTypes = definition.getTypes(WeaponType.KIND);

        this.unitTable   = content.getTable(UnitType.KIND);
        this.weaponTable = content.getTable(WeaponType.KIND);
        this.layers      = this.unitTable.getColumn(UnitProperties.MOVEMENT_LAYER);
        this.tags        = this.unitTable.getColumn(UnitProperties.TAGS);

        this.mountWeapons   = new WeaponType[this.unitTypes.getCount()][];
        this.mountFilters   = new TargetFilter.Resolved[this.unitTypes.getCount()][];
        this.weaponFilters  = new TargetFilter.Resolved[this.weaponTypes.getCount()];
        this.splashProfiles = new SplashProfile[this.weaponTypes.getCount()];

        this.maximumMountCount = findMountCount(definition);

        this.mountColumn  = this.unitTable.getColumn(UnitProperties.WEAPONS);
        this.filterColumn = this.weaponTable.getColumn(WeaponProperties.TARGETS);
        this.splashColumn = this.weaponTable.getColumn(WeaponProperties.SPLASH);

        this.unitQuery   = new StatQuery<>(game);
        this.weaponQuery = new StatQuery<>(game);

        this.mountWriteCount  = -1L;
        this.filterWriteCount = -1L;
        this.splashWriteCount = -1L;

        this.refresh();
    }

    /**
     * @return the stat modifiers and damage layers of the content
     */
    @NotNull ContentRules getRules() {
        return this.rules;
    }

    /**
     * @return the unit type table of the game
     */
    @NotNull TypeTable<UnitType> getUnitTable() {
        return this.unitTable;
    }

    /**
     * @return the weapon type table of the game
     */
    @NotNull TypeTable<WeaponType> getWeaponTable() {
        return this.weaponTable;
    }

    /**
     * @param unit the unit
     * @return the content index of the unit's type, or {@link TypeRegistry#NO_INDEX} for a unit without type
     */
    int getTypeIndex(@NotNull Unit unit) {
        UnitType type = unit.getType();

        return type != null ? this.unitTypes.indexOf(type) : TypeRegistry.NO_INDEX;
    }

    /**
     * @param weapon the weapon type
     * @return the content index of the weapon type
     */
    int getWeaponIndex(@NotNull WeaponType weapon) {
        return this.weaponTypes.requireIndex(weapon);
    }

    /**
     * @param typeIndex the content index of a unit type
     * @return the number of weapon mounts of the unit type
     */
    int getMountCount(int typeIndex) {
        this.refresh();

        return this.mountWeapons[typeIndex].length;
    }

    /**
     * @param typeIndex  the content index of a unit type
     * @param mountIndex the mount index, {@code 0} up to the mount count of the type minus one
     * @return the weapon of the mount
     */
    @NotNull WeaponType getWeapon(int typeIndex, int mountIndex) {
        this.refresh();

        return this.mountWeapons[typeIndex][mountIndex];
    }

    /**
     * @return the largest number of weapon mounts of a unit type
     */
    int getMaximumMountCount() {
        return this.maximumMountCount;
    }

    /**
     * @param weaponIndex the content index of a weapon type
     * @return the splash profile of the weapon type, {@link SplashProfile#NONE} without splash
     */
    @NotNull SplashProfile getSplashProfile(int weaponIndex) {
        this.refresh();

        return this.splashProfiles[weaponIndex];
    }


    /**
     * Finds the first mount of a unit type whose weapon filter and mount filter select a target type and the relation of its owner.
     *
     * @param typeIndex       the content index of the attacking unit type
     * @param targetTypeIndex the content index of the target unit type
     * @param relation        how the target's owner stands to the attacker's owner
     * @return the mount index, or {@link #NO_MOUNT} if no mount selects the target
     */
    int findTargetMount(int typeIndex, int targetTypeIndex, @NotNull TargetRelation relation) {
        this.refresh();

        for (int mountIndex = 0; mountIndex < this.mountWeapons[typeIndex].length; mountIndex++) {
            if (this.isMountTarget(typeIndex, mountIndex, targetTypeIndex, relation)) {
                return mountIndex;
            }
        }

        return NO_MOUNT;
    }

    /**
     * Checks whether the weapon filter and the mount filter of one mount of a unit type select a target type and the relation of its owner. When
     * neither filter lists relations, the standard combat attacks enemies only.
     *
     * @param typeIndex       the content index of the attacking unit type
     * @param mountIndex      the mount index
     * @param targetTypeIndex the content index of the target unit type
     * @param relation        how the target's owner stands to the attacker's owner
     * @return {@code true} if both filters select the target, {@code false} otherwise
     */
    boolean isMountTarget(int typeIndex, int mountIndex, int targetTypeIndex, @NotNull TargetRelation relation) {
        this.refresh();

        int weaponIndex = this.weaponTypes.indexOf(this.mountWeapons[typeIndex][mountIndex]);
        TargetFilter.Resolved weaponFilter = this.weaponFilters[weaponIndex];
        TargetFilter.Resolved mountFilter = this.mountFilters[typeIndex][mountIndex];
        boolean relationListed = weaponFilter.isRelationListed() || mountFilter != null && mountFilter.isRelationListed();

        if (relationListed ? !weaponFilter.matchesRelation(relation) || mountFilter != null && !mountFilter.matchesRelation(relation)
                           : relation != TargetRelation.ENEMY) {
            return false;
        }

        return this.isWeaponTarget(weaponIndex, targetTypeIndex) &&
               (mountFilter == null || mountFilter.matches(this.layers.get(targetTypeIndex), this.tags, targetTypeIndex));
    }

    /**
     * Checks whether the filter of a weapon type selects a target type.
     *
     * @param weaponIndex     the content index of the weapon type
     * @param targetTypeIndex the content index of the target unit type
     * @return {@code true} if the filter selects the target type, {@code false} otherwise
     */
    boolean isWeaponTarget(int weaponIndex, int targetTypeIndex) {
        this.refresh();

        return this.weaponFilters[weaponIndex].matches(this.layers.get(targetTypeIndex), this.tags, targetTypeIndex);
    }

    /**
     * Applies the content's modifiers of a unit stat.
     *
     * @param stat  the stat
     * @param owner the owner of the unit
     * @param type  the unit's type
     * @param unit  the unit
     * @param value the value before the modifiers
     * @return the value after the modifiers
     */
    int getUnitStat(@NotNull Stat<UnitType> stat, @NotNull Player owner, @NotNull UnitType type, @NotNull Unit unit, int value) {
        return this.rules.apply(stat, this.unitQuery.set(owner, type, type, unit), value);
    }

    /**
     * Applies the content's modifiers of a weapon stat.
     *
     * @param stat   the stat
     * @param owner  the owner of the unit
     * @param weapon the weapon type
     * @param unit   the unit that has the weapon
     * @param value  the value before the modifiers
     * @return the value after the modifiers
     */
    int getWeaponStat(@NotNull Stat<WeaponType> stat, @NotNull Player owner, @NotNull WeaponType weapon, @NotNull Unit unit, int value) {
        return this.rules.apply(stat, this.weaponQuery.set(owner, weapon, unit.getType(), unit), value);
    }

    /**
     * Resolves the mounts, filters and splash profiles again if their columns were written since they were last resolved.
     *
     * @throws IllegalStateException if a game gave a unit type more mounts than the content's largest mount count
     */
    private void refresh() {
        if (this.mountColumn.getWriteCount() != this.mountWriteCount) {
            for (int typeIndex = 0; typeIndex < this.mountWeapons.length; typeIndex++) {
                this.resolveMounts(typeIndex);
            }

            this.mountWriteCount = this.mountColumn.getWriteCount();
        }

        if (this.filterColumn.getWriteCount() != this.filterWriteCount || this.splashColumn.getWriteCount() != this.splashWriteCount) {
            for (int weaponIndex = 0; weaponIndex < this.weaponFilters.length; weaponIndex++) {
                this.weaponFilters[weaponIndex]  = this.filterColumn.get(weaponIndex).resolve(this.definition);
                this.splashProfiles[weaponIndex] = this.splashColumn.get(weaponIndex);
            }

            this.filterWriteCount = this.filterColumn.getWriteCount();
            this.splashWriteCount = this.splashColumn.getWriteCount();
        }
    }

    private void resolveMounts(int typeIndex) {
        List<WeaponMount> typeMounts = this.mountColumn.get(typeIndex);

        if (typeMounts.size() > this.maximumMountCount) {
            throw Exceptions.newIllegalStateException("The unit type {0} has {1} weapon mounts in this game; the content allows {2}.",
                                                      this.unitTypes.get(typeIndex), typeMounts.size(), this.maximumMountCount);
        }

        this.mountWeapons[typeIndex] = new WeaponType[typeMounts.size()];
        this.mountFilters[typeIndex] = new TargetFilter.Resolved[typeMounts.size()];

        for (int mountIndex = 0; mountIndex < typeMounts.size(); mountIndex++) {
            WeaponMount mount = typeMounts.get(mountIndex);
            TargetFilter mountTargets = mount.getTargets();

            this.weaponTypes.requireIndex(mount.getWeapon());

            this.mountWeapons[typeIndex][mountIndex] = mount.getWeapon();
            this.mountFilters[typeIndex][mountIndex] = mountTargets != null ? mountTargets.resolve(this.definition) : null;
        }
    }
}
