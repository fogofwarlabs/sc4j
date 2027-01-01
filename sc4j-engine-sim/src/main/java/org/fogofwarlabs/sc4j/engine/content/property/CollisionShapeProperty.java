package org.fogofwarlabs.sc4j.engine.content.property;

import org.fogofwarlabs.sc4j.engine.column.Column;
import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.content.type.TypeResolver;
import org.fogofwarlabs.sc4j.engine.content.value.CollisionShape;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Declares the collision shape of a type ({@link CollisionShape}). A row of the column holds {@value #VALUE_COUNT} values in world units: the
 * extent left of the position at {@link #LEFT_OFFSET}, above it at {@link #UP_OFFSET}, right of it at {@link #RIGHT_OFFSET} and below it at
 * {@link #DOWN_OFFSET}. The default is {@link CollisionShape#POINT}.
 */
public final class CollisionShapeProperty extends TypeProperty<CollisionShape> {
    /**
     * The number of values of one row.
     */
    public static final int VALUE_COUNT = 4;
    /**
     * The offset of the extent left of the position in a row.
     */
    public static final int LEFT_OFFSET = 0;
    /**
     * The offset of the extent above the position in a row.
     */
    public static final int UP_OFFSET = 1;
    /**
     * The offset of the extent right of the position in a row.
     */
    public static final int RIGHT_OFFSET = 2;
    /**
     * The offset of the extent below the position in a row.
     */
    public static final int DOWN_OFFSET = 3;

    private final @NotNull ColumnKey<IntColumn> columnKey;

    /**
     * Creates a {@link CollisionShapeProperty} instance; the default is {@link CollisionShape#POINT}.
     *
     * @param name the field name in data files
     * @throws IllegalArgumentException if the name is not a valid property name
     */
    public CollisionShapeProperty(@NotNull String name) {
        super(name);

        this.columnKey = ColumnKey.ofInt(name, 0, ColumnReset.KEEP);
    }

    /**
     * @return {@link CollisionShape#POINT}
     */
    @Override
    public @NotNull CollisionShape findDefaultValue() {
        return CollisionShape.POINT;
    }

    /**
     * Returns the number of values one row of the column holds.
     *
     * @param content the content the column is created for
     * @return {@value #VALUE_COUNT}, the four extents
     */
    @Override
    public int getWidth(@NotNull TypeResolver content) {
        return VALUE_COUNT;
    }


    /**
     * Creates the column of the property for a table, every shape a point.
     *
     * @param rowCount the number of rows, the type count or the player count times the type count
     * @param content  the content the table is created for
     * @return the created column of {@code rowCount} times {@value #VALUE_COUNT} values
     */
    @Override
    public @NotNull IntColumn createColumn(int rowCount, @NotNull TypeResolver content) {
        return this.columnKey.createColumn(rowCount * VALUE_COUNT);
    }

    /**
     * Writes the extents of a shape into one row of the column.
     *
     * @param column  the column the property created
     * @param row     the row
     * @param value   the shape
     * @param content the content the column was created for
     */
    @Override
    public void writeValue(@NotNull Column column, int row, @NotNull CollisionShape value, @NotNull TypeResolver content) {
        IntColumn values = (IntColumn) column;
        int offset = row * VALUE_COUNT;

        values.set(offset + LEFT_OFFSET, value.getLeft());
        values.set(offset + UP_OFFSET, value.getUp());
        values.set(offset + RIGHT_OFFSET, value.getRight());
        values.set(offset + DOWN_OFFSET, value.getDown());
    }

    /**
     * Reads the value of the property from a data file ({@link CollisionShape#readJson}).
     *
     * @param value    the parsed JSON value
     * @param location the location of the value, for diagnostics
     * @param context  resolves content ids
     * @return the shape
     * @throws IOException if the value is not a collision shape
     */
    @Override
    public @NotNull CollisionShape readJson(@NotNull Object value, @NotNull String location, @NotNull PropertyReadContext context) throws IOException {
        return CollisionShape.readJson(value, location, context);
    }
}
