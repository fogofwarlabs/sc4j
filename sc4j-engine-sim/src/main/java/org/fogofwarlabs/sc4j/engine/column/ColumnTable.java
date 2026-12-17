package org.fogofwarlabs.sc4j.engine.column;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.List;

/**
 * Holds the columns of one pool in registration order.
 * <p>
 * Determinism contract: allocation resets the {@link ColumnReset#ON_ALLOCATE} columns of the slot, the state hash mixes the hashed columns of a
 * slot and the state snapshot holds every column that is not local whole, each in registration order ({@link ColumnKey#getScope()}). The shared
 * state hash mixes the shared columns only, the full state hash the machine columns too. The hashes and the snapshot leave the local columns
 * out; a snapshot read leaves their values as they are.
 */
public final class ColumnTable implements SnapshotContributor {
    private final @NotNull ColumnKey<?> @NotNull [] keys;
    private final @NotNull Column @NotNull [] columns;

    private final @NotNull Column @NotNull [] resetColumns;
    private final @NotNull Column @NotNull [] sharedColumns;
    private final @NotNull Column @NotNull [] stateColumns;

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
        int stateCount = 0;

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

            if (this.keys[index].getScope() == StateScope.SHARED) {
                sharedCount++;
            }

            if (this.keys[index].getScope() != StateScope.LOCAL) {
                stateCount++;
            }
        }

        this.resetColumns  = new Column[resetCount];
        this.sharedColumns = new Column[sharedCount];
        this.stateColumns  = new Column[stateCount];

        this.length = length;

        int resetIndex = 0;
        int sharedIndex = 0;
        int stateIndex = 0;

        for (Column column : this.columns) {
            if (column.getKey().getReset() == ColumnReset.ON_ALLOCATE) {
                this.resetColumns[resetIndex] = column;
                resetIndex++;
            }

            if (column.getKey().getScope() == StateScope.SHARED) {
                this.sharedColumns[sharedIndex] = column;
                sharedIndex++;
            }

            if (column.getKey().getScope() != StateScope.LOCAL) {
                this.stateColumns[stateIndex] = column;
                stateIndex++;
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
     * Returns the column of a key. Meant for a system's attach, not for the tick.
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
     * Sets every column of one entity to its default in registration order, whatever its reset rule or scope.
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
     * Returns the sum of the {@link Column#getWriteCount()} of the columns of this table.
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
     * Mixes the column values of one slot into a state hash, in registration order: for the shared state hash ({@link StateScope#SHARED}) those
     * of the shared columns, for the full state hash ({@link StateScope#MACHINE}) those of the machine columns too. The local columns stay out.
     *
     * @param hash  the hash being computed
     * @param index the slot index
     * @param scope the latest scope the hash holds, {@link StateScope#SHARED} or {@link StateScope#MACHINE}
     */
    public void contributeStateHash(@NotNull StateHash hash, int index, @NotNull StateScope scope) {
        for (Column column : scope == StateScope.SHARED ? this.sharedColumns : this.stateColumns) {
            column.contributeStateHash(hash, index);
        }
    }

    /**
     * Mixes the column values of consecutive slots into a state hash, column by column in registration order, each column over the slots in
     * index order ({@link Column#contributeStateHash(StateHash, int, int)}): for the shared state hash ({@link StateScope#SHARED}) those of the
     * shared columns, for the full state hash ({@link StateScope#MACHINE}) those of the machine columns too. The local columns stay out.
     *
     * @param hash  the hash being computed
     * @param start the index of the first slot
     * @param end   the index after the last slot
     * @param scope the latest scope the hash holds, {@link StateScope#SHARED} or {@link StateScope#MACHINE}
     */
    public void contributeStateHash(@NotNull StateHash hash, int start, int end, @NotNull StateScope scope) {
        for (Column column : scope == StateScope.SHARED ? this.sharedColumns : this.stateColumns) {
            column.contributeStateHash(hash, start, end);
        }
    }

    /**
     * Tests whether this part can write its state concurrently with the other parts of its game that answer {@code true}
     * ({@link StateSnapshotBuffer#capture}). Such a part's {@link #writeSnapshot} only reads, or changes
     * only state that no other part's {@link #writeSnapshot}, {@link StateHashContributor#contributeStateHash} or
     * getter reads, and writes the same values on any thread. It never runs while the game runs a tick or while the same part writes its state for
     * another capture. A part made of other contributors answers for them too ({@link SnapshotContributor#isConcurrentCaptureReady}). A part that
     * answers {@code false} is written alone, after every part before it and before every part after it, as a single writer writes it.
     * <p>
     * Every column that the snapshot holds must be ready ({@link Column#canCaptureConcurrently()}).
     *
     * @return {@code true} if this part can write its state concurrently with other parts, {@code false} otherwise
     */
    @Override
    public boolean canCaptureConcurrently() {
        for (Column column : this.stateColumns) {
            if (!column.canCaptureConcurrently()) {
                return false;
            }
        }

        return true;
    }

    /**
     * Writes this part of the simulation state.
     * <p>
     * Writes the number of shared and machine columns, then each of these columns whole, in registration order; the local columns stay out.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        writer.writeInt(this.stateColumns.length);

        for (Column column : this.stateColumns) {
            column.writeSnapshot(writer);
        }
    }

    /**
     * Reads this part of the simulation state back, replacing the current values.
     * <p>
     * Reads every shared and machine column back, in registration order; the local columns keep theirs.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early or holds other columns
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        reader.readLength(this.stateColumns.length);

        for (Column column : this.stateColumns) {
            column.readSnapshot(reader);
        }
    }
}
