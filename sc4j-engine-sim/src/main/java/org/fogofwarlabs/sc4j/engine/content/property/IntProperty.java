package org.fogofwarlabs.sc4j.engine.content.property;

import org.fogofwarlabs.sc4j.base.json.JsonObjectReader;
import org.fogofwarlabs.sc4j.engine.column.Column;
import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.content.type.TypeResolver;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Declares an {@code int} property, stored in an {@link IntColumn}; a data file writes it as a JSON integer.
 */
public final class IntProperty extends TypeProperty<Integer> {
    private final int defaultValue;
    private final @NotNull ColumnKey<IntColumn> columnKey;

    /**
     * Creates an {@link IntProperty} instance with the default {@code 0}.
     *
     * @param name the field name in data files
     * @throws IllegalArgumentException if the name is not a valid property name
     */
    public IntProperty(@NotNull String name) {
        this(name, 0);
    }

    /**
     * Creates an {@link IntProperty} instance.
     *
     * @param name         the field name in data files
     * @param defaultValue the value of a type whose definition does not set the property
     * @throws IllegalArgumentException if the name is not a valid property name
     */
    public IntProperty(@NotNull String name, int defaultValue) {
        this(name, defaultValue, StateScope.SHARED);
    }

    /**
     * Creates an {@link IntProperty} instance whose column has a scope ({@link TypeProperty}).
     *
     * @param name         the field name in data files
     * @param defaultValue the value of a type whose definition does not set the property
     * @param scope        the scope of the column, {@link StateScope#SHARED} or {@link StateScope#MACHINE}
     * @throws IllegalArgumentException if the name is not a valid property name or the scope is {@link StateScope#LOCAL}
     */
    public IntProperty(@NotNull String name, int defaultValue, @NotNull StateScope scope) {
        super(name, scope);

        this.defaultValue = defaultValue;
        this.columnKey    = ColumnKey.ofInt(name, defaultValue, ColumnReset.KEEP);
    }

    /**
     * @return the value of a type whose definition does not set the property
     */
    @Override
    public @NotNull Integer findDefaultValue() {
        return this.defaultValue;
    }


    /**
     * Creates the column of the property for a table, every value at the default.
     *
     * @param rowCount the number of rows, the type count or the player count times the type count
     * @param content  the content the table is created for
     * @return the created column of {@code rowCount} values
     */
    @Override
    public @NotNull IntColumn createColumn(int rowCount, @NotNull TypeResolver content) {
        return this.columnKey.createColumn(rowCount);
    }

    /**
     * Writes the value of one row into the column of the property.
     *
     * @param column  the column the property created
     * @param row     the row
     * @param value   the value
     * @param content the content the column was created for
     */
    @Override
    public void writeValue(@NotNull Column column, int row, @NotNull Integer value, @NotNull TypeResolver content) {
        ((IntColumn) column).set(row, value);
    }

    /**
     * Reads the value of the property from a data file: a JSON integer of the {@code int} range.
     *
     * @param value    the parsed JSON value
     * @param location the location of the value, for diagnostics
     * @param context  resolves the content ids the value names
     * @return the value
     * @throws IOException if the value is not an integer of the {@code int} range
     */
    @Override
    public @NotNull Integer readJson(@NotNull Object value, @NotNull String location, @NotNull PropertyReadContext context) throws IOException {
        return JsonObjectReader.toInt(value, location);
    }
}
