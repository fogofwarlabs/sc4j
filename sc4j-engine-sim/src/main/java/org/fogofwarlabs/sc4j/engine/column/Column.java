package org.fogofwarlabs.sc4j.engine.column;

import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Holds the values of one column of a pool, indexed by the entity index, or of one property of a content table, indexed by the row and the
 * value within the row. In a one-based pool, index {@code 0} names no slot; a pool with a scratch slot keeps the scratch entity's values there.
 * <p>
 * The engine families are {@link IntColumn}, {@link ByteColumn}, {@link BooleanColumn}, {@link ValueColumn} and the entity reference column of
 * the pools. A mod adds a family by extending this class and creating its keys with {@link ColumnKey#of}.
 */
public abstract class Column {
    private final @NotNull ColumnKey<?> key;

    private long writeCount;

    /**
     * Creates a {@link Column} instance for a key.
     *
     * @param key the key the column was created for
     */
    protected Column(@NotNull ColumnKey<?> key) {
        this.key = key;

        this.writeCount = 0L;
    }

    /**
     * @return the key the column was created for
     */
    public @NotNull ColumnKey<?> getKey() {
        return this.key;
    }

    /**
     * @return the number of values, the highest entity index of the pool plus one, or the value count of a content table column
     */
    public abstract int getLength();

    /**
     * Returns the number of writes to this column. Every set and reset counts one, whether or not it changes the value; the count only grows.
     *
     * @return the write count
     */
    public final long getWriteCount() {
        return this.writeCount;
    }


    /**
     * Sets the value of one entity to the column default.
     *
     * @param index the entity index
     */
    public abstract void reset(int index);

    /**
     * Changes the number of entries of a pool column to a new pool capacity. Entries within both lengths keep their values; added entries get
     * the column default. Counts one write.
     *
     * @param length the number of entries, the highest entity index of the pool plus one
     */
    public abstract void resize(int length);

    /**
     * Mixes the value of one entity into the hash.
     *
     * @param hash  the hash being computed
     * @param index the entity index
     */
    public abstract void contributeStateHash(@NotNull StateHash hash, int index);

    /**
     * Mixes the values of consecutive entities into the hash, in index order.
     *
     * @param hash  the hash being computed
     * @param start the index of the first entity
     * @param end   the index after the last entity
     * @implSpec Mixes the value of each entity ({@link #contributeStateHash(StateHash, int)}) in index order. A column that holds its values in
     *         a primitive array mixes the range as a whole ({@link StateHash#mixInts}).
     */
    public void contributeStateHash(@NotNull StateHash hash, int start, int end) {
        for (int index = start; index < end; index++) {
            this.contributeStateHash(hash, index);
        }
    }

    /**
     * Tests whether this column can be written concurrently with other parts of its game ({@link StateSnapshotWriter}): its
     * {@link #writeSnapshot} reads only the column's own values. A pool or a table whose columns all answer {@code true} can be written
     * concurrently ({@link SnapshotContributor#canCaptureConcurrently()}).
     * <p>
     * Each class answers for the values it writes: a subclass whose {@link #writeSnapshot} reads further state combines the answer of its
     * superclass with its own, and answers {@code false} for state that other parts read or change.
     *
     * @return {@code true} if the column can be written concurrently with other parts, {@code false} otherwise
     * @implSpec Returns {@code false}.
     */
    public boolean canCaptureConcurrently() {
        return false;
    }

    /**
     * Writes every value of the column, in index order.
     *
     * @param writer the writer of the snapshot
     */
    public abstract void writeSnapshot(@NotNull StateSnapshotWriter writer);

    /**
     * Reads every value of the column back, replacing the current values; counts one write.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early or holds another number of values
     */
    public abstract void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException;

    /**
     * Counts one write; every set and reset of a subclass calls it.
     */
    protected final void recordWrite() {
        this.writeCount++;
    }
}
