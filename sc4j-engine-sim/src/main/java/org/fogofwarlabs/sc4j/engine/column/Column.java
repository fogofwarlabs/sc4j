package org.fogofwarlabs.sc4j.engine.column;

import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Holds the values of one column of a pool, indexed by the entity index, or of one property of a content table, indexed by the row (and
 * the value within a row of a property of several values per row). In a one-based pool, index {@code 0} exists but names no slot; a pool with
 * a scratch slot keeps the values of its scratch entity there ({@code engine.entity.pool.EntityPool#acquireScratch()}).
 * <p>
 * The engine families are {@link IntColumn}, {@link ByteColumn}, {@link BooleanColumn}, {@link ValueColumn} (immutable value objects with
 * their {@link ValueCodec}) and the entity reference column of the pools ({@code engine.entity.pool.EntityRefColumn}); a mod may add a family
 * by extending this class and creating its keys with {@link ColumnKey#of}.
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
     * @return the number of values, the pool capacity plus one, or the value count of a content table column
     */
    public abstract int getLength();

    /**
     * Returns the number of writes to this column: every set and every reset counts one, whether or not it changes the value. The count only grows,
     * so a reader that remembers it can tell that the column was not written since.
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
     * Changes the number of entries of a pool column when its pool changes its capacity (a growable pool grows, or reads a snapshot of another
     * capacity): the entries both lengths have keep their values, the added entries get the column default; counts one write.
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
