package org.fogofwarlabs.sc4j.engine.content.property;

import org.fogofwarlabs.sc4j.engine.column.Column;
import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.content.type.TypeResolver;
import org.fogofwarlabs.sc4j.engine.content.value.Footprint;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Declares the footprint of a type on the grid ({@link Footprint}). A row of the column holds {@value #VALUE_COUNT} values: the width at
 * {@link #WIDTH_OFFSET} and the height at {@link #HEIGHT_OFFSET}, in cells. The default is {@link Footprint#NONE}.
 */
public final class FootprintProperty extends TypeProperty<Footprint> {
    /**
     * The number of values of one row.
     */
    public static final int VALUE_COUNT = 2;
    /**
     * The offset of the width in a row.
     */
    public static final int WIDTH_OFFSET = 0;
    /**
     * The offset of the height in a row.
     */
    public static final int HEIGHT_OFFSET = 1;

    private final @NotNull ColumnKey<IntColumn> columnKey;

    /**
     * Creates a {@link FootprintProperty} instance; the default is {@link Footprint#NONE}.
     *
     * @param name the field name in data files
     * @throws IllegalArgumentException if the name is not a valid property name
     */
    public FootprintProperty(@NotNull String name) {
        super(name);

        this.columnKey = ColumnKey.ofInt(name, 0, ColumnReset.KEEP);
    }

    /**
     * @return {@link Footprint#NONE}
     */
    @Override
    public @NotNull Footprint findDefaultValue() {
        return Footprint.NONE;
    }

    /**
     * Returns the number of values one row of the column holds.
     *
     * @param content the content the column is created for
     * @return {@value #VALUE_COUNT}, the width and the height
     */
    @Override
    public int getWidth(@NotNull TypeResolver content) {
        return VALUE_COUNT;
    }


    /**
     * Creates the column of the property for a table, every footprint empty.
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
     * Writes the width and the height of a footprint into one row of the column.
     *
     * @param column  the column the property created
     * @param row     the row
     * @param value   the footprint
     * @param content the content the column was created for
     */
    @Override
    public void writeValue(@NotNull Column column, int row, @NotNull Footprint value, @NotNull TypeResolver content) {
        IntColumn values = (IntColumn) column;
        int offset = row * VALUE_COUNT;

        values.set(offset + WIDTH_OFFSET, value.getWidth());
        values.set(offset + HEIGHT_OFFSET, value.getHeight());
    }

    /**
     * Reads the value of the property from a data file ({@link Footprint#readJson}).
     *
     * @param value    the parsed JSON value
     * @param location the location of the value, for diagnostics
     * @param context  resolves content ids
     * @return the footprint
     * @throws IOException if the value is not a footprint
     */
    @Override
    public @NotNull Footprint readJson(@NotNull Object value, @NotNull String location, @NotNull PropertyReadContext context) throws IOException {
        return Footprint.readJson(value, location, context);
    }
}
