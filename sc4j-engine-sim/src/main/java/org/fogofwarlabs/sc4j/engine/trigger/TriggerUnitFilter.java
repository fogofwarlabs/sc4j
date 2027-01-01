package org.fogofwarlabs.sc4j.engine.trigger;

import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.table.TypeTable;
import org.fogofwarlabs.sc4j.engine.content.type.UnitTag;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.map.WorldRegion;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Names the units a trigger condition counts or a trigger action acts on: the units of the selected players, optionally of one unit type, with
 * one tag of their type and with their position in a region. Each run reads the region's current bounds ({@link #findCurrentRegion}). A unit inside a
 * container lies at the position of its outermost container ({@link Unit#findOutermostContainer()}).
 */
public final class TriggerUnitFilter {
    private final @NotNull PlayerSelector player;
    private final @Nullable UnitType unitType;
    private final @Nullable UnitTag unitTag;
    private final @Nullable WorldRegion region;

    /**
     * Creates a {@link TriggerUnitFilter} instance.
     *
     * @param player   the owners of the units
     * @param unitType the unit type, or {@code null} for any
     * @param unitTag  the tag the unit type has, or {@code null} for any
     * @param region   the region the unit position lies in, or {@code null} for the whole map
     */
    public TriggerUnitFilter(@NotNull PlayerSelector player, @Nullable UnitType unitType, @Nullable UnitTag unitTag, @Nullable WorldRegion region) {
        this.player   = player;
        this.unitType = unitType;
        this.unitTag  = unitTag;
        this.region   = region;
    }

    /**
     * @return the owners of the units
     */
    public @NotNull PlayerSelector getPlayer() {
        return this.player;
    }

    /**
     * @return the unit type, or {@code null} for any
     */
    public @Nullable UnitType findUnitType() {
        return this.unitType;
    }

    /**
     * @return the tag the unit type has, or {@code null} for any
     */
    public @Nullable UnitTag findUnitTag() {
        return this.unitTag;
    }

    /**
     * @return the region the unit position lies in, or {@code null} for the whole map
     */
    public @Nullable WorldRegion findRegion() {
        return this.region;
    }

    /**
     * Returns the region with its current bounds ({@link TriggerContext#resolveRegion}) for {@link #matches}.
     *
     * @param context the context of the evaluation
     * @return the region with its current bounds, or {@code null} for the whole map
     */
    public @Nullable WorldRegion findCurrentRegion(@NotNull TriggerContext context) {
        WorldRegion named = this.region;

        return named != null ? context.resolveRegion(named) : null;
    }


    /**
     * Counts the units the filter names.
     *
     * @param context the context of the evaluation
     * @return the number of units, or {@code -1} if the player selector names no player of the game
     */
    public int count(@NotNull TriggerContext context) {
        if (this.player.findFirst(context) == null) {
            return -1;
        }

        EntityPool<Unit> units = context.getGame().getPool(Unit.KIND);
        TypeTable<UnitType> table = context.getGame().getContent().getTable(UnitType.KIND);
        WorldRegion area = this.findCurrentRegion(context);
        int count = 0;

        for (Unit unit = units.findFirstUsed(); unit != null; unit = units.findNextUsed(unit)) {
            if (this.matches(context, table, area, unit)) {
                count++;
            }
        }

        return count;
    }

    /**
     * Finds the first unit in pool order that the filter names.
     *
     * @param context the context of the evaluation
     * @return the unit, or {@code null} if the filter names none
     */
    public @Nullable Unit findFirst(@NotNull TriggerContext context) {
        EntityPool<Unit> units = context.getGame().getPool(Unit.KIND);
        TypeTable<UnitType> table = context.getGame().getContent().getTable(UnitType.KIND);
        WorldRegion area = this.findCurrentRegion(context);

        for (Unit unit = units.findFirstUsed(); unit != null; unit = units.findNextUsed(unit)) {
            if (this.matches(context, table, area, unit)) {
                return unit;
            }
        }

        return null;
    }

    /**
     * Checks whether a unit is one the filter names.
     *
     * @param context the context of the evaluation
     * @param table   the unit type table of the game
     * @param area    the filter's region with its current bounds ({@link #findCurrentRegion}), or {@code null} for the whole map
     * @param unit    the unit
     * @return {@code true} if the unit has a type, is owned by a selected player and matches the type, tag and region, {@code false} otherwise
     */
    public boolean matches(@NotNull TriggerContext context, @NotNull TypeTable<UnitType> table, @Nullable WorldRegion area, @NotNull Unit unit) {
        UnitType type = unit.findType();
        Player owner = unit.findOwner();

        if (type == null || owner == null || this.unitType != null && type != this.unitType ||
            this.unitTag != null && !table.has(UnitProperties.TAGS, type, this.unitTag) || !this.player.selects(context, owner)) {
            return false;
        }

        if (area == null) {
            return true;
        }

        Unit outermost = unit.findOutermostContainer();
        Unit placed = outermost != null ? outermost : unit;

        return area.contains(placed.getPositionX(), placed.getPositionY());
    }
}
