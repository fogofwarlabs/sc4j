package org.fogofwarlabs.sc4j.engine.content.table;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.column.BooleanColumn;
import org.fogofwarlabs.sc4j.engine.column.Column;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.column.ValueColumn;
import org.fogofwarlabs.sc4j.engine.content.property.*;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentDefinition;
import org.fogofwarlabs.sc4j.engine.content.type.ContentKind;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Holds the per-game values of a list of properties of one content kind: one column per stored property, in registration order, each with
 * a fixed number of rows. The type table has one row per type; the player table one row per player and type.
 * <p>
 * Write rules (determinism contract):
 * <ul>
 *     <li>Only the simulation writes: tick phases, systems, commands, triggers and the loading of map settings or a saved game before the first
 *     tick. A write takes effect for every later read; there is no notification and no undo.</li>
 *     <li>A write never changes the rows or the columns; a value is any {@code int} (or {@code boolean}, or immutable value object of a
 *     {@link ValueProperty}) the column holds, and the engine does not validate it. A mod that needs narrower values (its own storage widths)
 *     clamps or wraps them before it writes.</li>
 *     <li>The state hash mixes one {@code 64}-bit digest of the table: the hash of every column in registration order, each value in index
 *     order. The digest is recomputed only after a write: every write to a column counts one ({@link Column#getWriteCount()}), and an unchanged
 *     count reuses the last digest. A table without rows or columns mixes nothing.</li>
 *     <li>The state snapshot holds the row count, the column count and every column whole, in the order of the hash.</li>
 * </ul>
 * <p>
 * The values are reached in one of two forms. The typed accessors of the subclasses name the type (and the player) and find the column of
 * the property through the property's index ({@link TypeProperty#getIndex}) in an array, without a search; they are for code that reads a few
 * values. A system that reads values every tick resolves the column of each property once, when it is attached ({@code getColumn}), and reads
 * it by index: a row of a type is its index ({@link #indexOf}); a property of width {@code n} ({@link TypeProperty#getWidth}) holds {@code n}
 * values per row, row-major.
 *
 * @param <T> the identity type
 */
public abstract sealed class PropertyTable<T extends ContentType> implements StateHashContributor, SnapshotContributor permits TypeTable, PlayerTable {
    /**
     * The column index of a constant property, which has no column.
     */
    private static final int NO_COLUMN = -1;

    private final @NotNull ContentDefinition content;
    private final @NotNull ContentKind<T> kind;
    private final @NotNull TypeRegistry<T> types;

    private final int rowCount;
    private final @NotNull TypeProperty<?> @NotNull [] properties;
    private final @NotNull Column @NotNull [] columns;
    private final int @NotNull [] columnIndices;

    private final @NotNull TableDigest digest;

    /**
     * Creates a {@link PropertyTable} instance with one column per stored property, every value at the property default.
     *
     * @param content    the content definition, whose registries resolve the type references
     * @param kind       the kind of the table
     * @param properties the properties in registration order; a constant property gets no column
     * @param rowCount   the number of rows
     */
    PropertyTable(@NotNull ContentDefinition content, @NotNull ContentKind<T> kind, @NotNull List<@NotNull TypeProperty<?>> properties, int rowCount) {
        List<TypeProperty<?>> stored = new ArrayList<>(properties.size());
        List<Column> columns = new ArrayList<>(properties.size());
        int[] columnIndices = new int[properties.size()];

        for (int index = 0; index < properties.size(); index++) {
            TypeProperty<?> property = properties.get(index);
            Column column = property.createColumn(rowCount, content);

            columnIndices[index] = NO_COLUMN;

            if (column != null) {
                columnIndices[index] = columns.size();

                stored.add(property);
                columns.add(column);
            }
        }

        this.content = content;
        this.kind    = kind;
        this.types   = content.getTypes(kind);

        this.rowCount      = rowCount;
        this.properties    = stored.toArray(new TypeProperty<?>[0]);
        this.columns       = columns.toArray(new Column[0]);
        this.columnIndices = columnIndices;

        this.digest = new TableDigest();
    }

    /**
     * @return the kind of the table
     */
    public final @NotNull ContentKind<T> getKind() {
        return this.kind;
    }

    /**
     * @return the number of types of the kind
     */
    public final int getTypeCount() {
        return this.types.getCount();
    }

    /**
     * Returns the index of a type of the kind in the content definition, the row of its values in a type table. Allocates nothing.
     *
     * @param type the type
     * @return the type index, or {@link TypeRegistry#NO_INDEX} if the type is not registered in the content
     */
    public final int indexOf(@NotNull T type) {
        return this.types.indexOf(type);
    }

    /**
     * Returns the column of an {@code int} property.
     *
     * @param property the property
     * @return the column
     * @throws IllegalArgumentException if the property is not a stored property of the table
     */
    public final @NotNull IntColumn getColumn(@NotNull IntProperty property) {
        return (IntColumn) this.getColumn((TypeProperty<?>) property);
    }

    /**
     * Returns the column of a {@code boolean} property.
     *
     * @param property the property
     * @return the column
     * @throws IllegalArgumentException if the property is not a stored property of the table
     */
    public final @NotNull BooleanColumn getColumn(@NotNull BooleanProperty property) {
        return (BooleanColumn) this.getColumn((TypeProperty<?>) property);
    }

    /**
     * Returns the column of a type reference property: the index of the referenced type, {@link TypeRegistry#NO_INDEX} for none.
     *
     * @param property the property
     * @return the column
     * @throws IllegalArgumentException if the property is not a stored property of the table
     */
    public final @NotNull IntColumn getColumn(@NotNull ReferenceProperty<?> property) {
        return (IntColumn) this.getColumn((TypeProperty<?>) property);
    }

    /**
     * Returns the column of a cost property: one amount per resource kind and row, at {@code row * kindCount + kindIndex}.
     *
     * @param property the property
     * @return the column
     * @throws IllegalArgumentException if the property is not a stored property of the table
     */
    public final @NotNull IntColumn getColumn(@NotNull CostProperty property) {
        return (IntColumn) this.getColumn((TypeProperty<?>) property);
    }

    /**
     * Returns the column of a type set property: {@link TypeSetProperty#getWidth} words per row ({@link TypeSetProperty#contains}).
     *
     * @param property the property
     * @return the column
     * @throws IllegalArgumentException if the property is not a stored property of the table
     */
    public final @NotNull IntColumn getColumn(@NotNull TypeSetProperty<?> property) {
        return (IntColumn) this.getColumn((TypeProperty<?>) property);
    }

    /**
     * Returns the column of an amounts property: one amount per type of the amount kind and row, at {@code row * typeCount + typeIndex}.
     *
     * @param property the property
     * @return the column
     * @throws IllegalArgumentException if the property is not a stored property of the table
     */
    public final @NotNull IntColumn getColumn(@NotNull AmountsProperty<?> property) {
        return (IntColumn) this.getColumn((TypeProperty<?>) property);
    }

    /**
     * Returns the column of a footprint property: {@link FootprintProperty#VALUE_COUNT} values per row.
     *
     * @param property the property
     * @return the column
     * @throws IllegalArgumentException if the property is not a stored property of the table
     */
    public final @NotNull IntColumn getColumn(@NotNull FootprintProperty property) {
        return (IntColumn) this.getColumn((TypeProperty<?>) property);
    }

    /**
     * Returns the column of a collision shape property: {@link CollisionShapeProperty#VALUE_COUNT} values per row.
     *
     * @param property the property
     * @return the column
     * @throws IllegalArgumentException if the property is not a stored property of the table
     */
    public final @NotNull IntColumn getColumn(@NotNull CollisionShapeProperty property) {
        return (IntColumn) this.getColumn((TypeProperty<?>) property);
    }

    /**
     * Returns the column of a per-game value property: one immutable value object per row.
     *
     * @param <V>      the value type
     * @param property the property
     * @return the column
     * @throws IllegalArgumentException if the property is not a stored property of the table
     */
    @SuppressWarnings("unchecked")
    public final <V> @NotNull ValueColumn<V> getColumn(@NotNull ValueProperty<V> property) {
        // A value property creates a column of its own value type.
        return (ValueColumn<V>) this.getColumn((TypeProperty<?>) property);
    }

    /**
     * Returns the column of a stored property of any family, such as a mod's own.
     *
     * @param property the property
     * @return the column the property created
     * @throws IllegalArgumentException if the property is not a stored property of the table
     */
    public final @NotNull Column getColumn(@NotNull TypeProperty<?> property) {
        int propertyIndex = property.getIndex();

        if (propertyIndex >= 0 && propertyIndex < this.columnIndices.length) {
            int columnIndex = this.columnIndices[propertyIndex];

            if (columnIndex != NO_COLUMN && this.properties[columnIndex] == property) {
                return this.columns[columnIndex];
            }
        }

        throw Exceptions.newIllegalArgumentException("The property {0} has no column in the {1} table.", property, this.kind);
    }

    /**
     * Checks whether a property is a stored property of the table.
     *
     * @param property the property
     * @return {@code true} if the table has a column of the property, {@code false} otherwise
     */
    public final boolean hasColumn(@NotNull TypeProperty<?> property) {
        int propertyIndex = property.getIndex();

        if (propertyIndex < 0 || propertyIndex >= this.columnIndices.length) {
            return false;
        }

        int columnIndex = this.columnIndices[propertyIndex];

        return columnIndex != NO_COLUMN && this.properties[columnIndex] == property;
    }


    /**
     * Mixes this table into the hash: its digest, recomputed from every column if the table was written since the last digest, as the class
     * description says. Allocates nothing.
     *
     * @param hash the hash being computed
     */
    @Override
    public final void contributeStateHash(@NotNull StateHash hash) {
        if (this.rowCount == 0 || this.columns.length == 0) {
            return;
        }

        long writeCount = this.getWriteCount();

        if (this.digest.needsUpdate(writeCount)) {
            StateHash values = this.digest.start();

            for (Column column : this.columns) {
                for (int index = 0; index < column.getLength(); index++) {
                    column.contributeStateHash(values, index);
                }
            }

            this.digest.finish(writeCount);
        }

        hash.mixLong(this.digest.getValue());
    }

    /**
     * Writes this table: the row count, the column count, then every column whole.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public final void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        writer.writeInt(this.rowCount);
        writer.writeInt(this.columns.length);

        for (Column column : this.columns) {
            column.writeSnapshot(writer);
        }
    }

    /**
     * Reads this table back, replacing the current values; the next state hash recomputes the digest.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early or holds other rows or columns
     */
    @Override
    public final void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        reader.readLength(this.rowCount);
        reader.readLength(this.columns.length);

        for (Column column : this.columns) {
            column.readSnapshot(reader);
        }
    }

    /**
     * @return the content definition the table was created from
     */
    final @NotNull ContentDefinition getContent() {
        return this.content;
    }

    /**
     * Returns the index of a type that must be registered in the content.
     *
     * @param type the type
     * @return the type index
     * @throws IllegalArgumentException if the type is not registered in the content
     */
    final int requireIndex(@NotNull T type) {
        return this.types.requireIndex(type);
    }

    /**
     * @return the stored properties in registration order, the properties of the columns
     */
    final @NotNull TypeProperty<?> @NotNull [] getStoredProperties() {
        return this.properties;
    }

    /**
     * Writes the initial value of one row of a stored property.
     *
     * @param <V>      the value type
     * @param property the property
     * @param row      the row
     * @param value    the value
     * @throws IllegalArgumentException if the value names a type that is not registered in the content
     */
    final <V> void initialize(@NotNull TypeProperty<V> property, int row, @Nullable V value) {
        property.writeValue(this.getColumn(property), row, value, this.content);
    }

    private long getWriteCount() {
        long writeCount = 0L;

        for (Column column : this.columns) {
            writeCount += column.getWriteCount();
        }

        return writeCount;
    }
}
