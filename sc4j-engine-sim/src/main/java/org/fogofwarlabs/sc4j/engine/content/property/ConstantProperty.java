package org.fogofwarlabs.sc4j.engine.content.property;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.column.Column;
import org.fogofwarlabs.sc4j.engine.content.type.TypeResolver;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Declares a constant property of an immutable value object, such as the weapon mounts of a unit type or the splash profile of a weapon type:
 * the value stays in the type definitions and has no column in the per-game table, so every game of a content has the same value. A system
 * resolves the values of every type once, when it is attached. A data file writes the value in the form its reader reads. A value a game may
 * change during the game is a {@link ValueProperty}.
 *
 * @param <V> the value type, immutable
 */
public final class ConstantProperty<V> extends TypeProperty<V> {
    private final @NotNull V defaultValue;
    private final @NotNull PropertyValueReader<V> reader;

    /**
     * Creates a {@link ConstantProperty} instance.
     *
     * @param name         the field name in data files
     * @param defaultValue the value of a type whose definition does not set the property
     * @param reader       reads a value from a data file
     * @throws IllegalArgumentException if the name is not a valid property name
     */
    public ConstantProperty(@NotNull String name, @NotNull V defaultValue, @NotNull PropertyValueReader<V> reader) {
        super(name);

        this.defaultValue = defaultValue;
        this.reader       = reader;
    }

    /**
     * @return the value of a type whose definition does not set the property
     */
    @Override
    public @NotNull V getDefaultValue() {
        return this.defaultValue;
    }


    /**
     * Returns {@code null}: the property is constant and has no column.
     *
     * @param rowCount the number of rows
     * @param content  the content the table is created for
     * @return {@code null}
     */
    @Override
    public @Nullable Column createColumn(int rowCount, @NotNull TypeResolver content) {
        return null;
    }

    /**
     * Fails: the property has no column.
     *
     * @param column  the column
     * @param row     the row
     * @param value   the value
     * @param content the content
     * @throws UnsupportedOperationException always
     */
    @Override
    public void writeValue(@NotNull Column column, int row, @Nullable V value, @NotNull TypeResolver content) {
        throw Exceptions.newUnsupportedOperationException("The constant property {0} has no column.", this);
    }

    /**
     * Reads the value of the property from a data file through the reader of the property.
     *
     * @param value    the parsed JSON value
     * @param location the location of the value, for diagnostics
     * @param context  resolves the content ids the value names
     * @return the value
     * @throws IOException if the value is not a value of the property or names a missing type
     */
    @Override
    public @NotNull V readJson(@NotNull Object value, @NotNull String location, @NotNull PropertyReadContext context) throws IOException {
        return this.reader.read(value, location, context);
    }
}
