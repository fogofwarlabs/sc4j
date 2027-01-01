package org.fogofwarlabs.sc4j.engine.spatial;

import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.property.CollisionShapeProperty;
import org.fogofwarlabs.sc4j.engine.content.table.GameContent;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.jetbrains.annotations.NotNull;

/**
 * Reads the bounds of a unit from the collision shape of its type ({@link UnitProperties#COLLISION}): the engine default {@link UnitBounds}. The
 * rectangle extends from the position by the shape's left, up, right and down extents, edges inclusive; a unit without type is the point of
 * its position. A unit is placed while it has a type and is not in the game off the map ({@link Unit#isInWorld()}).
 * <p>
 * Determinism contract: the bounds read the unit and the table only, change nothing and allocate nothing.
 */
public final class TableUnitBounds implements UnitBounds {
    private final @NotNull IntColumn shapes;

    /**
     * Creates a {@link TableUnitBounds} instance over the unit type table of a game.
     *
     * @param content the content tables of the game
     */
    public TableUnitBounds(@NotNull GameContent content) {
        this.shapes = content.getTable(UnitType.KIND).getColumn(UnitProperties.COLLISION);
    }

    /**
     * @param unit the unit
     * @return the left edge of the unit
     */
    @Override
    public int getLeft(@NotNull Unit unit) {
        UnitType type = unit.findType();

        if (type == null) {
            return unit.getPositionX();
        }

        return unit.getPositionX() - this.getExtent(unit.getTypeIndex(), CollisionShapeProperty.LEFT_OFFSET);
    }

    /**
     * @param unit the unit
     * @return the top edge of the unit
     */
    @Override
    public int getTop(@NotNull Unit unit) {
        UnitType type = unit.findType();

        if (type == null) {
            return unit.getPositionY();
        }

        return unit.getPositionY() - this.getExtent(unit.getTypeIndex(), CollisionShapeProperty.UP_OFFSET);
    }

    /**
     * @param unit the unit
     * @return the right edge of the unit, inclusive
     */
    @Override
    public int getRight(@NotNull Unit unit) {
        UnitType type = unit.findType();

        if (type == null) {
            return unit.getPositionX();
        }

        return unit.getPositionX() + this.getExtent(unit.getTypeIndex(), CollisionShapeProperty.RIGHT_OFFSET);
    }

    /**
     * @param unit the unit
     * @return the bottom edge of the unit, inclusive
     */
    @Override
    public int getBottom(@NotNull Unit unit) {
        UnitType type = unit.findType();

        if (type == null) {
            return unit.getPositionY();
        }

        return unit.getPositionY() + this.getExtent(unit.getTypeIndex(), CollisionShapeProperty.DOWN_OFFSET);
    }

    /**
     * @param unit the unit
     * @return the width of the unit's bounds in world units
     */
    @Override
    public int getWidth(@NotNull Unit unit) {
        return this.getRight(unit) - this.getLeft(unit) + 1;
    }

    /**
     * @param unit the unit
     * @return the height of the unit's bounds in world units
     */
    @Override
    public int getHeight(@NotNull Unit unit) {
        return this.getBottom(unit) - this.getTop(unit) + 1;
    }

    /**
     * @param unit the unit
     * @return the x coordinate of the point a nearest search measures the unit from
     */
    @Override
    public int getCenterX(@NotNull Unit unit) {
        return unit.getPositionX();
    }

    /**
     * @param unit the unit
     * @return the y coordinate of the point a nearest search measures the unit from
     */
    @Override
    public int getCenterY(@NotNull Unit unit) {
        return unit.getPositionY();
    }

    /**
     * Checks whether a unit is placed in the world. A search around a placed unit starts at its own edges, around a hidden one at its center point.
     * A unit in the game off the map ({@link Unit#isInWorld()}) is hidden.
     * <p>
     * A unit without type is hidden too.
     *
     * @param unit the unit
     * @return {@code true} if the unit is placed in the world, {@code false} if it is hidden
     */
    @Override
    public boolean isPlaced(@NotNull Unit unit) {
        return unit.findType() != null && (unit.isInWorld() || !unit.isInGame());
    }

    private int getExtent(int typeIndex, int offset) {
        return this.shapes.get(typeIndex * CollisionShapeProperty.VALUE_COUNT + offset);
    }
}
