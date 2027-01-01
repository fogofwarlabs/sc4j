package org.fogofwarlabs.sc4j.engine.content.property;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.column.BooleanColumn;
import org.fogofwarlabs.sc4j.engine.column.Column;
import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.content.type.TypeResolver;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Declares a {@code boolean} property, stored in a {@link BooleanColumn}; a data file writes it as {@code true} or {@code false}.
 */
public final class BooleanProperty extends TypeProperty<Boolean> {
    private final boolean defaultValue;
    private final @NotNull ColumnKey<BooleanColumn> columnKey;

    /**
     * Creates a {@link BooleanProperty} instance.
     *
     * @param name         the field name in data files
     * @param defaultValue the value of a type whose definition does not set the property
     * @throws IllegalArgumentException if the name is not a valid property name
     */
    public BooleanProperty(@NotNull String name, boolean defaultValue) {
        this(name, defaultValue, StateScope.SHARED);
    }

    /**
     * Creates a {@link BooleanProperty} instance whose column has a scope ({@link TypeProperty}).
     *
     * @param name         the field name in data files
     * @param defaultValue the value of a type whose definition does not set the property
     * @param scope        the scope of the column, {@link StateScope#SHARED} or {@link StateScope#MACHINE}
     * @throws IllegalArgumentException if the name is not a valid property name or the scope is {@link StateScope#LOCAL}
     */
    public BooleanProperty(@NotNull String name, boolean defaultValue, @NotNull StateScope scope) {
        super(name, scope);

        this.defaultValue = defaultValue;
        this.columnKey    = ColumnKey.ofBoolean(name, defaultValue, ColumnReset.KEEP);
    }

    /**
     * @return the value of a type whose definition does not set the property
     */
    @Override
    public @NotNull Boolean findDefaultValue() {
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
    public @NotNull BooleanColumn createColumn(int rowCount, @NotNull TypeResolver content) {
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
    public void writeValue(@NotNull Column column, int row, @NotNull Boolean value, @NotNull TypeResolver content) {
        ((BooleanColumn) column).set(row, value);
    }

    /**
     * Reads the value of the property from a data file: {@code true} or {@code false}.
     *
     * @param value    the parsed JSON value
     * @param location the location of the value, for diagnostics
     * @param context  resolves the content ids the value names
     * @return the value
     * @throws IOException if the value is not a JSON boolean
     */
    @Override
    public @NotNull Boolean readJson(@NotNull Object value, @NotNull String location, @NotNull PropertyReadContext context) throws IOException {
        if (!(value instanceof Boolean flag)) {
            throw Exceptions.newIOException("{0}: expected true or false, found {1}.", location, value);
        }

        return flag;
    }
}
