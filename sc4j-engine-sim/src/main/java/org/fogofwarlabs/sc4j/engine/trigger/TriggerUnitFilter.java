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
 * Names the units a trigger condition counts or a trigger action acts on: the units of a player, optionally of one unit type, with one tag of
 * their type and with their position in a region. Each run reads the region's current bounds ({@link #findCurrentRegion}).
 */
public final class TriggerUnitFilter {
    private final @NotNull PlayerSelector player;
    private final @Nullable UnitType unitType;
    private final @Nullable UnitTag unitTag;
    private final @Nullable WorldRegion region;

    /**
     * Creates a {@link TriggerUnitFilter} instance.
     *
     * @param player   the owner of the units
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
     * @return the owner of the units
     */
    public @NotNull PlayerSelector getPlayer() {
        return this.player;
    }

    /**
     * @return the unit type, or {@code null} for any
     */
    public @Nullable UnitType getUnitType() {
        return this.unitType;
    }

    /**
     * @return the tag the unit type has, or {@code null} for any
     */
    public @Nullable UnitTag getUnitTag() {
        return this.unitTag;
    }

    /**
     * @return the region the unit position lies in, or {@code null} for the whole map
     */
    public @Nullable WorldRegion getRegion() {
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
        Player owner = this.player.resolve(context);

        if (owner == null) {
            return -1;
        }

        EntityPool<Unit> units = context.getGame().getPool(Unit.KIND);
        TypeTable<UnitType> table = context.getGame().getContent().getTable(UnitType.KIND);
        WorldRegion area = this.findCurrentRegion(context);
        int count = 0;

        for (Unit unit = units.getFirstUsed(); unit != null; unit = units.getNextUsed(unit)) {
            if (this.matches(table, owner, area, unit)) {
                count++;
            }
        }

        return count;
    }

    /**
     * Finds the first unit in pool order that the filter names.
     *
     * @param context the context of the evaluation
     * @return the unit, or {@code null} if the filter names none or its player selector names no player of the game
     */
    public @Nullable Unit findFirst(@NotNull TriggerContext context) {
        Player owner = this.player.resolve(context);

        if (owner == null) {
            return null;
        }

        EntityPool<Unit> units = context.getGame().getPool(Unit.KIND);
        TypeTable<UnitType> table = context.getGame().getContent().getTable(UnitType.KIND);
        WorldRegion area = this.findCurrentRegion(context);

        for (Unit unit = units.getFirstUsed(); unit != null; unit = units.getNextUsed(unit)) {
            if (this.matches(table, owner, area, unit)) {
                return unit;
            }
        }

        return null;
    }

    /**
     * Checks whether a unit is one the filter names.
     *
     * @param table the unit type table of the game
     * @param owner the player the filter's selector names
     * @param area  the filter's region with its current bounds ({@link #findCurrentRegion}), or {@code null} for the whole map
     * @param unit  the unit
     * @return {@code true} if the unit has a type, is owned by the player and matches the type, tag and region, {@code false} otherwise
     */
    public boolean matches(@NotNull TypeTable<UnitType> table, @NotNull Player owner, @Nullable WorldRegion area, @NotNull Unit unit) {
        UnitType type = unit.getType();

        return type != null && unit.getOwner() == owner && (this.unitType == null || type == this.unitType) &&
               (this.unitTag == null || table.has(UnitProperties.TAGS, type, this.unitTag)) &&
               (area == null || area.contains(unit.getPositionX(), unit.getPositionY()));
    }
}
