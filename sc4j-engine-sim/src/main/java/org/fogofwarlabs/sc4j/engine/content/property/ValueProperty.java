package org.fogofwarlabs.sc4j.engine.content.property;

import org.fogofwarlabs.sc4j.engine.column.*;
import org.fogofwarlabs.sc4j.engine.content.type.TypeResolver;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Declares a per-game property of an immutable value object, such as the weapon mounts of a unit type or the splash profile of a weapon type:
 * the values of the definitions are copied into a {@link ValueColumn} of the per-game table, so a game may replace the value of a type during
 * the game (a trigger, a mod rule or a game that mirrors its own memory) without touching the definitions or another game. The column is
 * mixed into the state hash and written to the state snapshot with the table, through the codec of the value type ({@link ValueCodec}).
 * <p>
 * A system that resolves the values into its own form reads the column once, keeps its write count ({@link Column#getWriteCount()}) and
 * resolves again only when the count changed, so the unchanged path allocates nothing. A data file writes the value in the form its reader
 * reads. A property whose value never changes during a game may stay a {@link ConstantProperty}, which has no column.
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
        super(name);

        this.defaultValue = defaultValue;
        this.reader       = reader;
        this.columnKey    = ColumnKey.ofValue(name, defaultValue, codec, ColumnReset.KEEP);
    }

    /**
     * @return the value of a type whose definition does not set the property
     */
    @Override
    public @NotNull V getDefaultValue() {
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
