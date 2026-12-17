package org.fogofwarlabs.sc4j.engine.column;

import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.Arrays;

/**
 * Holds one {@code int} per entity, or a fixed number of them ({@link #getWidth()}, {@link ColumnKey#ofInts}). A column family whose
 * {@code int} values carry a further declaration, such as the pool they name entities of, extends this class.
 */
public class IntColumn extends Column {
    private final int defaultValue;
    private final int width;

    private int @NotNull [] values;

    /**
     * Creates an {@link IntColumn} instance with every value at the default.
     *
     * @param key          the key the column is created for
     * @param defaultValue the default value
     * @param width        the number of values per entry
     * @param length       the number of entries, the highest entity index of the pool plus one, or the value count of a content table column
     */
    protected IntColumn(@NotNull ColumnKey<? extends IntColumn> key, int defaultValue, int width, int length) {
        super(key);

        this.defaultValue = defaultValue;
        this.width        = width;

        this.values = new int[Math.multiplyExact(length, width)];

        Arrays.fill(this.values, defaultValue);
    }

    /**
     * @return the number of values: the width times the number of entries of a pool column, or the value count of a content table column
     */
    @Override
    public int getLength() {
        return this.values.length;
    }

    /**
     * @return the number of values per entity
     */
    public int getWidth() {
        return this.width;
    }

    /**
     * Returns the value of one entity.
     *
     * @param index the entity index
     * @return the value
     */
    public int get(int index) {
        return this.values[index];
    }

    /**
     * Sets the value of one entity.
     *
     * @param index the entity index
     * @param value the value
     */
    public void set(int index, int value) {
        this.values[index] = value;

        this.recordWrite();
    }

    /**
     * Returns one value of an entity of a column with several values per entity.
     *
     * @param index    the entity index
     * @param position the position of the value, {@code 0} up to the width less one
     * @return the value
     */
    public int get(int index, int position) {
        return this.values[index * this.width + position];
    }

    /**
     * Sets one value of an entity of a column with several values per entity.
     *
     * @param index    the entity index
     * @param position the position of the value, {@code 0} up to the width less one
     * @param value    the value
     */
    public void set(int index, int position, int value) {
        this.values[index * this.width + position] = value;

        this.recordWrite();
    }


    /**
     * Sets the values of one entity to the column default.
     *
     * @param index the entity index
     */
    @Override
    public void reset(int index) {
        int start = index * this.width;

        Arrays.fill(this.values, start, start + this.width, this.defaultValue);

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
        int valueCount = Math.multiplyExact(length, this.width);

        this.values = Arrays.copyOf(this.values, valueCount);

        if (valueCount > previousLength) {
            Arrays.fill(this.values, previousLength, valueCount, this.defaultValue);
        }

        this.recordWrite();
    }

    /**
     * Mixes the values of one entity into the hash.
     *
     * @param hash  the hash being computed
     * @param index the entity index
     */
    @Override
    public void contributeStateHash(@NotNull StateHash hash, int index) {
        int start = index * this.width;

        for (int position = start; position < start + this.width; position++) {
            hash.mix(this.values[position]);
        }
    }

    /**
     * Mixes the values of consecutive entities into the hash, in index order.
     * <p>
     * Mixes the values of the range as a whole ({@link StateHash#mixInts}).
     *
     * @param hash  the hash being computed
     * @param start the index of the first entity
     * @param end   the index after the last entity
     */
    @Override
    public void contributeStateHash(@NotNull StateHash hash, int start, int end) {
        hash.mixInts(this.values, start * this.width, end * this.width);
    }

    /**
     * Tests whether this column can be written concurrently with other parts of its game ({@link StateSnapshotWriter}): its
     * {@link #writeSnapshot} reads only the column's own values. A pool or a table whose columns all answer {@code true} can be written
     * concurrently ({@link SnapshotContributor#canCaptureConcurrently()}).
     * <p>
     * This class answers for its own values. A subclass whose {@link #writeSnapshot} reads other state answers for that state too.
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
        writer.writeInts(this.values);
    }

    /**
     * Reads every value of the column back, replacing the current values; counts one write.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early or holds another number of values
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        reader.readInts(this.values);

        this.recordWrite();
    }
}
