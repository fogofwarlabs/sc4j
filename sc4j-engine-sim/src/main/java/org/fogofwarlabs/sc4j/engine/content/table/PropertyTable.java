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
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Holds the per-game values of a list of properties of one content kind: one column per stored property, in registration order, each with
 * a fixed number of rows. The type table has one row per type; the player table one row per player and type.
 * <p>
 * Only the simulation writes the values. A write never changes the rows or the columns, and the engine does not validate the values.
 * <p>
 * The state hash mixes one {@code 64}-bit digest of the table: every column in registration order, each value in index order. The digest is
 * recomputed only after a write ({@link Column#getWriteCount()}). A table without rows or columns mixes nothing. The state snapshot holds the
 * row count, the column count and every column whole, in the order of the hash.
 * <p>
 * A column has the scope of its property ({@link TypeProperty#getScope()}): the shared state hash mixes the digest of the
 * {@link StateScope#SHARED} columns only, the full state hash that of every column. The snapshot holds every column, and a restore brings a
 * {@link StateScope#MACHINE} column back as any other.
 * <p>
 * The typed accessors of the subclasses take the type (and the player). The column accessors ({@code getColumn}) give the column of a
 * property to read by index: the row of a type is its index ({@link #indexOf}); a property of width {@code n} ({@link TypeProperty#getWidth})
 * holds {@code n} values per row, row-major.
 *
 * @param <T> the identity type
 */
public abstract sealed class PropertyTable<T extends ContentType> implements StateHashContributor, SnapshotContributor permits TypeTable, PlayerTable {
    /**
     * The column index of a constant property, which has no column.
     */
    private static final int NO_COLUMN = -1;
    /**
     * The kept write count of a column whose hash is not kept.
     */
    private static final long NO_WRITE_COUNT = -1L;

    /**
     * Holds one column of the table: its stored property, its values and the hash of the column alone, kept until the column is written.
     */
    private static final class StoredColumn {
        private final @NotNull TypeProperty<?> property;
        private final @NotNull Column values;

        private long hash;
        private long hashWriteCount;

        private StoredColumn(@NotNull TypeProperty<?> property, @NotNull Column values) {
            this.property = property;
            this.values   = values;

            this.hash           = 0L;
            this.hashWriteCount = NO_WRITE_COUNT;
        }

        /**
         * @return the stored property of the column
         */
        private @NotNull TypeProperty<?> getProperty() {
            return this.property;
        }

        /**
         * @return the values of the column
         */
        private @NotNull Column getValues() {
            return this.values;
        }

        /**
         * @return the kept hash of the column alone
         */
        private long getHash() {
            return this.hash;
        }

        /**
         * @return {@code true} if the shared state hash holds the column, {@code false} if only the full one does
         */
        private boolean isShared() {
            return this.property.getScope() == StateScope.SHARED;
        }

        /**
         * Keeps the hash of the column alone, taken after the writes counted so far.
         */
        private void keepHash(long hash) {
            this.hash           = hash;
            this.hashWriteCount = this.values.getWriteCount();
        }

        /**
         * @return {@code true} if the kept hash is that of the current values, {@code false} if the column was written since
         */
        private boolean holdsHash() {
            return this.hashWriteCount == this.values.getWriteCount();
        }
    }

    private final @NotNull ContentDefinition content;
    private final @NotNull ContentKind<T> kind;
    private final @NotNull TypeRegistry<T> types;

    private final int rowCount;
    private final @NotNull StoredColumn @NotNull [] columns;
    private final @NotNull List<@NotNull TypeProperty<?>> columnProperties;
    private final int @NotNull [] columnIndices;

    private final boolean machineColumns;

    private final @NotNull TableDigest digest;
    private final @NotNull TableDigest sharedDigest;

    private final @NotNull StateHash columnHash;

    /**
     * Creates a {@link PropertyTable} instance with one column per stored property, every value at the property default.
     *
     * @param content    the content definition, whose registries resolve the type references
     * @param kind       the kind of the table
     * @param properties the properties in registration order; a constant property gets no column
     * @param rowCount   the number of rows
     */
    PropertyTable(@NotNull ContentDefinition content, @NotNull ContentKind<T> kind, @NotNull List<@NotNull TypeProperty<?>> properties, int rowCount) {
        List<StoredColumn> columns = new ArrayList<>(properties.size());
        int[] columnIndices = new int[properties.size()];
        boolean machineColumns = false;

        for (int index = 0; index < properties.size(); index++) {
            TypeProperty<?> property = properties.get(index);
            Column values = property.createColumn(rowCount, content);

            columnIndices[index] = NO_COLUMN;

            if (values != null) {
                StoredColumn column = new StoredColumn(property, values);

                columnIndices[index] = columns.size();
                machineColumns |= !column.isShared();

                columns.add(column);
            }
        }

        this.content = content;
        this.kind    = kind;
        this.types   = content.getTypes(kind);

        this.rowCount         = rowCount;
        this.columns          = columns.toArray(new StoredColumn[0]);
        this.columnProperties = columns.stream().<TypeProperty<?>>map(StoredColumn::getProperty).toList();
        this.columnIndices    = columnIndices;

        this.machineColumns = machineColumns;

        this.digest       = new TableDigest();
        this.sharedDigest = new TableDigest();

        this.columnHash = new StateHash();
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
     * @return the number of columns, one per stored property
     */
    public final int getColumnCount() {
        return this.columns.length;
    }

    /**
     * @return the stored properties in registration order, one per column; a column has the scope of its property
     */
    public final @NotNull List<@NotNull TypeProperty<?>> getColumnProperties() {
        return this.columnProperties;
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
        return this.requireStoredColumn(property).getValues();
    }

    /**
     * Checks whether a property is a stored property of the table.
     *
     * @param property the property
     * @return {@code true} if the table has a column of the property, {@code false} otherwise
     */
    public final boolean hasColumn(@NotNull TypeProperty<?> property) {
        return this.findStoredColumn(property) != null;
    }


    /**
     * Mixes this part of the simulation state into the hash, as the pass of a scope holds it.
     * <p>
     * Mixes the digest of this table, recomputed if a hashed column was written since the last digest: in the shared pass the digest of the
     * shared columns, in the full pass that of every column, each column as {@link #contributeColumnStateHash} mixes it. Allocates nothing.
     *
     * @param hash  the hash being computed
     * @param scope the scope of the pass, {@link StateScope#SHARED} for the shared state hash or {@link StateScope#MACHINE} for the full one
     */
    @Override
    public final void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope) {
        if (this.rowCount == 0 || this.columns.length == 0) {
            return;
        }

        boolean sharedOnly = scope == StateScope.SHARED && this.machineColumns;
        TableDigest current = sharedOnly ? this.sharedDigest : this.digest;
        long writeCount = this.getWriteCount(sharedOnly);

        if (current.needsUpdate(writeCount)) {
            StateHash values = current.start();

            for (StoredColumn column : this.columns) {
                if (sharedOnly && !column.isShared()) {
                    continue;
                }

                values.startPart();
                column.getValues().contributeStateHash(values, 0, column.getValues().getLength());
                column.keepHash(values.getPartValue());
            }

            current.finish(writeCount);
        }

        hash.mixLong(current.getValue());
    }

    /**
     * Mixes every value of the column of a stored property into the hash, in index order, as the digest of the table does. The digest stays
     * unchanged. Allocates nothing.
     *
     * @param hash     the hash being computed
     * @param property the stored property ({@link #getColumnProperties()})
     * @throws IllegalArgumentException if the property is not a stored property of the table
     */
    public final void contributeColumnStateHash(@NotNull StateHash hash, @NotNull TypeProperty<?> property) {
        Column values = this.requireStoredColumn(property).getValues();

        values.contributeStateHash(hash, 0, values.getLength());
    }

    /**
     * Mixes the values of consecutive rows of the column of a stored property into the hash, in index order, as the digest of the table does.
     * The digest stays unchanged. Allocates nothing.
     *
     * @param hash     the hash being computed
     * @param property the stored property ({@link #getColumnProperties()})
     * @param firstRow the first row
     * @param rowCount the number of rows
     * @throws IllegalArgumentException  if the property is not a stored property of the table
     * @throws IndexOutOfBoundsException if the rows are outside the table
     */
    final void contributeColumnStateHash(@NotNull StateHash hash, @NotNull TypeProperty<?> property, int firstRow, int rowCount) {
        Column values = this.requireStoredColumn(property).getValues();
        int width = property.getWidth(this.content);

        Objects.checkFromIndexSize(firstRow, rowCount, this.rowCount);

        values.contributeStateHash(hash, firstRow * width, (firstRow + rowCount) * width);
    }

    /**
     * Computes the hash of the column of a stored property alone: every value in index order mixed into a reset hash, as
     * {@link #contributeColumnStateHash} mixes them. The hash is kept until the column is written; recomputing the digest of the table keeps the
     * hash of each column it mixes too. Allocates nothing.
     *
     * @param property the stored property ({@link #getColumnProperties()})
     * @return the hash of the column
     * @throws IllegalArgumentException if the property is not a stored property of the table
     */
    public final long computeColumnStateHash(@NotNull TypeProperty<?> property) {
        StoredColumn column = this.requireStoredColumn(property);

        if (!column.holdsHash()) {
            StateHash hash = this.columnHash.reset();

            column.getValues().contributeStateHash(hash, 0, column.getValues().getLength());
            column.keepHash(hash.getValue());
        }

        return column.getHash();
    }

    /**
     * Checks whether this part holds state its shared pass leaves out. The game asks its content, pools and systems once, after its systems are
     * attached ({@link Game#hasMachineState()}). A part made of other contributors answers for them too.
     * <p>
     * Checks whether a column of this table is {@link StateScope#MACHINE}.
     *
     * @return {@code true} if the table has a machine column, {@code false} otherwise
     */
    @Override
    public final boolean hasMachineState() {
        return this.machineColumns;
    }

    /**
     * Tests whether this part can write its state concurrently with the other parts of its game that answer {@code true}
     * ({@link StateSnapshotBuffer#capture}). Such a part's {@link #writeSnapshot} only reads, or changes
     * only state that no other part's {@link #writeSnapshot}, {@link StateHashContributor#contributeStateHash} or getter reads, and writes the same
     * values on any thread. It never runs while the game runs a tick or while the same part writes its state for another capture. A part made of
     * other contributors answers for them too ({@link SnapshotContributor#isConcurrentCaptureReady}). A part that answers {@code false} is written
     * alone, after every part before it and before every part after it, as a single writer writes it.
     * <p>
     * Every column must be ready ({@link Column#canCaptureConcurrently()}).
     *
     * @return {@code true} if this part can write its state concurrently with other parts, {@code false} otherwise
     */
    @Override
    public boolean canCaptureConcurrently() {
        for (StoredColumn column : this.columns) {
            if (!column.getValues().canCaptureConcurrently()) {
                return false;
            }
        }

        return true;
    }

    /**
     * Writes this part of the simulation state: the row count, the column count, then every column whole.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public final void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        writer.writeInt(this.rowCount);
        writer.writeInt(this.columns.length);

        for (StoredColumn column : this.columns) {
            column.getValues().writeSnapshot(writer);
        }
    }

    /**
     * Reads this part of the simulation state back, replacing the current values. The next state hash recomputes the digest.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early or holds other rows or columns
     */
    @Override
    public final void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        reader.readLength(this.rowCount);
        reader.readLength(this.columns.length);

        for (StoredColumn column : this.columns) {
            column.getValues().readSnapshot(reader);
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

    /**
     * Sums the write counts of the hashed columns: the shared columns only, or every column.
     */
    private long getWriteCount(boolean sharedOnly) {
        long writeCount = 0L;

        for (StoredColumn column : this.columns) {
            if (!sharedOnly || column.isShared()) {
                writeCount += column.getValues().getWriteCount();
            }
        }

        return writeCount;
    }

    /**
     * Finds the stored column of a property.
     *
     * @param property the property
     * @return the column, or {@code null} if the property is not a stored property of the table
     */
    private @Nullable StoredColumn findStoredColumn(@NotNull TypeProperty<?> property) {
        int propertyIndex = property.getIndex();

        if (propertyIndex < 0 || propertyIndex >= this.columnIndices.length) {
            return null;
        }

        int columnIndex = this.columnIndices[propertyIndex];

        if (columnIndex == NO_COLUMN || this.columns[columnIndex].getProperty() != property) {
            return null;
        }

        return this.columns[columnIndex];
    }

    /**
     * Returns the stored column of a property that must be a stored property of the table.
     *
     * @param property the property
     * @return the column
     * @throws IllegalArgumentException if the property is not a stored property of the table
     */
    private @NotNull StoredColumn requireStoredColumn(@NotNull TypeProperty<?> property) {
        StoredColumn column = this.findStoredColumn(property);

        if (column == null) {
            throw Exceptions.newIllegalArgumentException("The property {0} has no column in the {1} table.", property, this.kind);
        }

        return column;
    }
}
