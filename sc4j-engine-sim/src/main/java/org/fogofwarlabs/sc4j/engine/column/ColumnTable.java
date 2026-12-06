package org.fogofwarlabs.sc4j.engine.column;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.snapshot.LocalSnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.List;

/**
 * Holds the columns of one pool in registration order.
 * <p>
 * Determinism contract: allocation resets the {@link ColumnReset#ON_ALLOCATE} columns of the slot and the state hash mixes every shared column of a
 * slot, both in registration order; the state snapshot holds every shared column whole, in registration order. The hash and the shared part of the
 * snapshot leave the local columns out ({@link ColumnKey#isLocal()}): a read of a snapshot leaves their values as they are, and only a change of the
 * capacity changes their length ({@link #resize}). The local section of the snapshot holds every restored local column whole, in registration order
 * ({@link ColumnKey#isRestored()}, {@link #writeLocalSnapshot}).
 */
public final class ColumnTable implements SnapshotContributor, LocalSnapshotContributor {
    private final @NotNull ColumnKey<?> @NotNull [] keys;
    private final @NotNull Column @NotNull [] columns;

    private final @NotNull Column @NotNull [] resetColumns;
    private final @NotNull Column @NotNull [] sharedColumns;
    private final @NotNull Column @NotNull [] restoredColumns;

    private int length;

    /**
     * Creates a {@link ColumnTable} instance with one column per key.
     *
     * @param keys   the keys in registration order
     * @param length the number of values of each column, the highest entity index of the pool plus one
     * @throws IllegalArgumentException if a key is listed twice
     */
    public ColumnTable(@NotNull List<@NotNull ColumnKey<?>> keys, int length) {
        this.keys    = keys.toArray(new ColumnKey<?>[0]);
        this.columns = new Column[this.keys.length];

        int resetCount = 0;
        int sharedCount = 0;
        int restoredCount = 0;

        for (int index = 0; index < this.keys.length; index++) {
            for (int earlier = 0; earlier < index; earlier++) {
                if (this.keys[earlier] == this.keys[index]) {
                    throw Exceptions.newIllegalArgumentException("The column {0} is registered twice.", this.keys[index]);
                }
            }

            this.columns[index] = this.keys[index].createColumn(length);

            if (this.keys[index].getReset() == ColumnReset.ON_ALLOCATE) {
                resetCount++;
            }

            if (!this.keys[index].isLocal()) {
                sharedCount++;
            }

            if (this.keys[index].isRestored()) {
                restoredCount++;
            }
        }

        this.resetColumns    = new Column[resetCount];
        this.sharedColumns   = new Column[sharedCount];
        this.restoredColumns = new Column[restoredCount];

        this.length = length;

        int resetIndex = 0;
        int sharedIndex = 0;
        int restoredIndex = 0;

        for (Column column : this.columns) {
            if (column.getKey().getReset() == ColumnReset.ON_ALLOCATE) {
                this.resetColumns[resetIndex] = column;
                resetIndex++;
            }

            if (!column.getKey().isLocal()) {
                this.sharedColumns[sharedIndex] = column;
                sharedIndex++;
            }

            if (column.getKey().isRestored()) {
                this.restoredColumns[restoredIndex] = column;
                restoredIndex++;
            }
        }
    }

    /**
     * @return the number of columns
     */
    public int getCount() {
        return this.columns.length;
    }

    /**
     * @return the number of values of each column, also when the table has no column
     */
    public int getLength() {
        return this.length;
    }

    /**
     * Returns the key of one column.
     *
     * @param index the column position in registration order
     * @return the key
     */
    public @NotNull ColumnKey<?> getKey(int index) {
        return this.keys[index];
    }

    /**
     * Returns one column.
     *
     * @param index the column position in registration order
     * @return the column
     */
    public @NotNull Column getColumn(int index) {
        return this.columns[index];
    }

    /**
     * Returns the column of a key. A system calls this once, when it is attached, and keeps the column.
     *
     * @param <C> the column type
     * @param key the key
     * @return the column
     * @throws IllegalArgumentException if the key is not registered for this pool
     */
    public <C extends Column> @NotNull C get(@NotNull ColumnKey<C> key) {
        for (int index = 0; index < this.keys.length; index++) {
            if (this.keys[index] == key) {
                return key.getColumnType().cast(this.columns[index]);
            }
        }

        throw Exceptions.newIllegalArgumentException("The column {0} is not registered for this pool.", key);
    }

    /**
     * Checks whether a key is registered for this pool.
     *
     * @param key the key
     * @return {@code true} if the key is registered, {@code false} otherwise
     */
    public boolean contains(@NotNull ColumnKey<?> key) {
        for (ColumnKey<?> registered : this.keys) {
            if (registered == key) {
                return true;
            }
        }

        return false;
    }


    /**
     * Sets the {@link ColumnReset#ON_ALLOCATE} columns of one slot to their defaults, in registration order.
     *
     * @param index the slot index
     */
    public void resetSlot(int index) {
        for (Column column : this.resetColumns) {
            column.reset(index);
        }
    }

    /**
     * Sets every column of one entity to its default, in registration order, whatever its reset rule: the shared and the local columns.
     *
     * @param index the entity index
     */
    public void resetAllColumns(int index) {
        for (Column column : this.columns) {
            column.reset(index);
        }
    }

    /**
     * Changes the number of values of every column when the pool changes its capacity ({@link Column#resize}).
     *
     * @param length the number of values of each column, the highest entity index of the pool plus one
     */
    public void resize(int length) {
        for (Column column : this.columns) {
            column.resize(length);
        }

        this.length = length;
    }

    /**
     * Returns the number of writes to the columns of this table: the sum of their {@link Column#getWriteCount()}, which only grows.
     *
     * @return the write count
     */
    public long getWriteCount() {
        long writeCount = 0L;

        for (Column column : this.columns) {
            writeCount += column.getWriteCount();
        }

        return writeCount;
    }

    /**
     * Mixes every shared column value of one slot into the hash, in registration order; the local columns stay out.
     *
     * @param hash  the hash being computed
     * @param index the slot index
     */
    public void contributeStateHash(@NotNull StateHash hash, int index) {
        for (Column column : this.sharedColumns) {
            column.contributeStateHash(hash, index);
        }
    }

    /**
     * Writes this part of the simulation state.
     * <p>
     * Writes every shared column whole, in registration order; the local columns stay out.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        writer.writeInt(this.sharedColumns.length);

        for (Column column : this.sharedColumns) {
            column.writeSnapshot(writer);
        }
    }

    /**
     * Reads this part of the simulation state back, replacing the current values.
     * <p>
     * Reads every shared column back, in registration order; the local columns keep theirs.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early or holds other columns
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        reader.readLength(this.sharedColumns.length);

        for (Column column : this.sharedColumns) {
            column.readSnapshot(reader);
        }
    }

    /**
     * Writes the local values of this part into the local section of a state snapshot.
     * <p>
     * Writes every restored local column whole, in registration order; the shared columns and the other local columns stay out.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeLocalSnapshot(@NotNull StateSnapshotWriter writer) {
        writer.writeInt(this.restoredColumns.length);

        for (Column column : this.restoredColumns) {
            column.writeSnapshot(writer);
        }
    }

    /**
     * Reads the local values of this part back from the local section of a state snapshot, replacing the current values.
     * <p>
     * Reads every restored local column back, in registration order; the other local columns keep theirs.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the local section ends early or holds other columns
     */
    @Override
    public void readLocalSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        reader.readLength(this.restoredColumns.length);

        for (Column column : this.restoredColumns) {
            column.readSnapshot(reader);
        }
    }
}
