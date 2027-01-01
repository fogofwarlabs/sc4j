package org.fogofwarlabs.sc4j.engine.content.property;

import org.fogofwarlabs.sc4j.engine.column.*;
import org.fogofwarlabs.sc4j.engine.content.type.TypeResolver;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Declares a per-game property of an immutable value object, such as the weapon mounts of a unit type. The values of the definitions are
 * copied into a {@link ValueColumn} of the per-game table, where a game may replace the value of a type. The column is hashed and
 * snapshotted through the codec of the value type ({@link ValueCodec}); {@link Column#getWriteCount()} tells a reader that a value changed. A
 * data file writes the value in the form its reader reads.
 *
 * @param <V> the value type, immutable
 */
public final class ValueProperty<V> extends TypeProperty<V> {
    private final @NotNull V defaultValue;
    private final @NotNull PropertyValueReader<V> reader;
    private final @NotNull ColumnKey<ValueColumn<V>> columnKey;

    /**
     * Creates a {@link ValueProperty} instance.
     *
     * @param name         the field name in data files
     * @param defaultValue the value of a type whose definition does not set the property
     * @param reader       reads a value from a data file
     * @param codec        mixes a value into the state hash and writes it to the state snapshot and back
     * @throws IllegalArgumentException if the name is not a valid property name
     */
    public ValueProperty(@NotNull String name, @NotNull V defaultValue, @NotNull PropertyValueReader<V> reader, @NotNull ValueCodec<V> codec) {
        this(name, defaultValue, reader, codec, StateScope.SHARED);
    }

    /**
     * Creates a {@link ValueProperty} instance whose column has a scope ({@link TypeProperty}).
     *
     * @param name         the field name in data files
     * @param defaultValue the value of a type whose definition does not set the property
     * @param reader       reads a value from a data file
     * @param codec        mixes a value into the state hash and writes it to the state snapshot and back
     * @param scope        the scope of the column, {@link StateScope#SHARED} or {@link StateScope#MACHINE}
     * @throws IllegalArgumentException if the name is not a valid property name or the scope is {@link StateScope#LOCAL}
     */
    public ValueProperty(@NotNull String name, @NotNull V defaultValue, @NotNull PropertyValueReader<V> reader, @NotNull ValueCodec<V> codec,
                         @NotNull StateScope scope) {
        super(name, scope);

        this.defaultValue = defaultValue;
        this.reader       = reader;
        this.columnKey    = ColumnKey.ofValue(name, defaultValue, codec, ColumnReset.KEEP);
    }

    /**
     * @return the value of a type whose definition does not set the property
     */
    @Override
    public @NotNull V findDefaultValue() {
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
    public @NotNull ValueColumn<V> createColumn(int rowCount, @NotNull TypeResolver content) {
        return this.columnKey.createColumn(rowCount);
    }

    /**
     * Writes the value of one row into the column of the property.
     *
     * @param column  the column the property created
     * @param row     the row
     * @param value   the value, {@code null} for the default
     * @param content the content the column was created for
     */
    @Override
    @SuppressWarnings("unchecked")
    public void writeValue(@NotNull Column column, int row, @Nullable V value, @NotNull TypeResolver content) {
        // The property created the column with its own key.
        ((ValueColumn<V>) column).set(row, value != null ? value : this.defaultValue);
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
