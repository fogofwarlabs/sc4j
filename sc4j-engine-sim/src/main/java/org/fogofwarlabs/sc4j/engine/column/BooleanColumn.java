package org.fogofwarlabs.sc4j.engine.column;

import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.Arrays;

/**
 * Holds one {@code boolean} per entity.
 */
public final class BooleanColumn extends Column {
    private final boolean defaultValue;

    private boolean @NotNull [] values;

    /**
     * Creates a {@link BooleanColumn} instance with every value at the default.
     *
     * @param key          the key the column is created for
     * @param defaultValue the default value
     * @param length       the number of values, the highest entity index of the pool plus one, or the value count of a content table column
     */
    BooleanColumn(@NotNull ColumnKey<BooleanColumn> key, boolean defaultValue, int length) {
        super(key);

        this.defaultValue = defaultValue;

        this.values = new boolean[length];

        Arrays.fill(this.values, defaultValue);
    }

    /**
     * @return the number of values, the highest entity index of the pool plus one, or the value count of a content table column
     */
    @Override
    public int getLength() {
        return this.values.length;
    }

    /**
     * Returns the value of one entity.
     *
     * @param index the entity index
     * @return the value
     */
    public boolean get(int index) {
        return this.values[index];
    }

    /**
     * Sets the value of one entity.
     *
     * @param index the entity index
     * @param value the value
     */
    public void set(int index, boolean value) {
        this.values[index] = value;

        this.recordWrite();
    }


    /**
     * Sets the value of one entity to the column default.
     *
     * @param index the entity index
     */
    @Override
    public void reset(int index) {
        this.values[index] = this.defaultValue;

        this.recordWrite();
    }

    /**
     * Changes the number of entries of a pool column to a new pool capacity. Entries within both lengths keep their values; added entries get
     * the column default. Counts one write.
     *
     * @param length the number of entries, the highest entity index of the pool plus one
     */
    @Override
    public void resize(int length) {
        int previousLength = this.values.length;

        this.values = Arrays.copyOf(this.values, length);

        if (length > previousLength) {
            Arrays.fill(this.values, previousLength, length, this.defaultValue);
        }

        this.recordWrite();
    }

    /**
     * Mixes the value of one entity into the hash.
     *
     * @param hash  the hash being computed
     * @param index the entity index
     */
    @Override
    public void contributeStateHash(@NotNull StateHash hash, int index) {
        hash.mixBoolean(this.values[index]);
    }

    /**
     * Mixes the values of consecutive entities into the hash, in index order.
     * <p>
     * Mixes the values of the range as a whole ({@link StateHash#mixBooleans}).
     *
     * @param hash  the hash being computed
     * @param start the index of the first entity
     * @param end   the index after the last entity
     */
    @Override
    public void contributeStateHash(@NotNull StateHash hash, int start, int end) {
        hash.mixBooleans(this.values, start, end);
    }

    /**
     * Tests whether this column can be written concurrently with other parts of its game ({@link StateSnapshotWriter}): its
     * {@link #writeSnapshot} reads only the column's own values. A pool or a table whose columns all answer {@code true} can be written
     * concurrently ({@link SnapshotContributor#canCaptureConcurrently()}).
     *
     * @return {@code true}
     */
    @Override
    public boolean canCaptureConcurrently() {
        return true;
    }

    /**
     * Writes every value of the column, in index order.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        writer.writeBooleans(this.values);
    }

    /**
     * Reads every value of the column back, replacing the current values; counts one write.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early or holds another number of values
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        reader.readBooleans(this.values);

        this.recordWrite();
    }
}
