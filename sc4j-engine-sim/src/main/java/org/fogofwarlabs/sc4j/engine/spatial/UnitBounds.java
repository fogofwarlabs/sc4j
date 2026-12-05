package org.fogofwarlabs.sc4j.engine.spatial;

import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.jetbrains.annotations.NotNull;

/**
 * Reads the bounds of a unit: the inclusive edges of its rectangle, its size, the point a nearest search measures from and whether the unit is
 * placed in the world. It is a service of the game ({@link org.fogofwarlabs.sc4j.engine.game.Game#getUnitBounds()}) that the spatial index,
 * collision, pathfinding, combat, harvesting and the group arrival share; the engine default reads the collision shape of the unit's type
 * ({@link TableUnitBounds}), and a game definition sets another one with
 * {@link org.fogofwarlabs.sc4j.engine.game.GameDefinition.Builder#setUnitBounds}.
 * <p>
 * Coordinates are world units. Determinism contract: every method reads the game state only, changes nothing and allocates nothing.
 */
public interface UnitBounds {
    /**
     * @param unit the unit
     * @return the left edge of the unit
     */
    int getLeft(@NotNull Unit unit);

    /**
     * @param unit the unit
     * @return the top edge of the unit
     */
    int getTop(@NotNull Unit unit);

    /**
     * @param unit the unit
     * @return the right edge of the unit, inclusive
     */
    int getRight(@NotNull Unit unit);

    /**
     * @param unit the unit
     * @return the bottom edge of the unit, inclusive
     */
    int getBottom(@NotNull Unit unit);

    /**
     * @param unit the unit
     * @return the width of the unit's bounds in world units
     */
    int getWidth(@NotNull Unit unit);

    /**
     * @param unit the unit
     * @return the height of the unit's bounds in world units
     */
    int getHeight(@NotNull Unit unit);

    /**
     * @param unit the unit
     * @return the x coordinate of the point a nearest search measures the unit from
     */
    int getCenterX(@NotNull Unit unit);

    /**
     * @param unit the unit
     * @return the y coordinate of the point a nearest search measures the unit from
     */
    int getCenterY(@NotNull Unit unit);

    /**
     * Checks whether a unit is placed in the world. A search around a placed unit starts at its own edges, around a hidden one at its center point.
     *
     * @param unit the unit
     * @return {@code true} if the unit is placed in the world, {@code false} if it is hidden
     */
    boolean isPlaced(@NotNull Unit unit);

    /**
     * Measures the gap between the bounds of two units: the larger of the horizontal and the vertical gap between the rectangles, {@code 0}
     * when they touch or overlap.
     *
     * @param unit      the first unit
     * @param otherUnit the second unit
     * @return the gap in world units
     */
    default int getGap(@NotNull Unit unit, @NotNull Unit otherUnit) {
        int horizontalGap = Math.max(this.getLeft(otherUnit) - this.getRight(unit), this.getLeft(unit) - this.getRight(otherUnit)) - 1;
        int verticalGap = Math.max(this.getTop(otherUnit) - this.getBottom(unit), this.getTop(unit) - this.getBottom(otherUnit)) - 1;

        return Math.max(0, Math.max(horizontalGap, verticalGap));
    }
}
