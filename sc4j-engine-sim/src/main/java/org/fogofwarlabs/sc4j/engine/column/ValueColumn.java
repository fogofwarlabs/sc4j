package org.fogofwarlabs.sc4j.engine.column;

import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.Arrays;

/**
 * Holds one immutable value object per entity or per row of a content table ({@link ColumnKey#ofValue}). A changed value is set as a new value
 * object. The column's {@link ValueCodec} mixes the values into the state hash and writes them to the state snapshot.
 *
 * @param <V> the value type, immutable
 */
public final class ValueColumn<V> extends Column {
    private final @NotNull V defaultValue;
    private final @NotNull ValueCodec<V> codec;

    private @NotNull Object @NotNull [] values;

    /**
     * Creates a {@link ValueColumn} instance with every value at the default.
     *
     * @param key          the key the column is created for
     * @param defaultValue the default value
     * @param codec        mixes, writes and reads the values
     * @param length       the number of values, the highest entity index of the pool plus one, or the row count of a content table column
     */
    ValueColumn(@NotNull ColumnKey<ValueColumn<V>> key, @NotNull V defaultValue, @NotNull ValueCodec<V> codec, int length) {
        super(key);

        this.defaultValue = defaultValue;
        this.codec        = codec;

        this.values = new Object[length];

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
     * @return the codec that mixes, writes and reads the values
     */
    public @NotNull ValueCodec<V> getCodec() {
        return this.codec;
    }

    /**
     * Returns the value of one entity or row. Allocates nothing.
     *
     * @param index the entity index or the row
     * @return the value
     */
    @SuppressWarnings("unchecked")
    public @NotNull V get(int index) {
        // The column stores only values of its type.
        return (V) this.values[index];
    }

    /**
     * Sets the value of one entity or row.
     *
     * @param index the entity index or the row
     * @param value the value
     */
    public void set(int index, @NotNull V value) {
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
     * Mixes the value of one entity into the hash through the codec.
     *
     * @param hash  the hash being computed
     * @param index the entity index
     */
    @Override
    public void contributeStateHash(@NotNull StateHash hash, int index) {
        this.codec.contributeStateHash(hash, this.get(index));
    }

    /**
     * Tests whether this column can be written concurrently with other parts of its game ({@link StateSnapshotWriter}): its
     * {@link #writeSnapshot} reads only the column's own values. A pool or a table whose columns all answer {@code true} can be written
     * concurrently ({@link SnapshotContributor#canCaptureConcurrently()}).
     * <p>
     * The codec of the values answers ({@link ValueCodec#canCaptureConcurrently()}).
     *
     * @return {@code true} if the column can be written concurrently with other parts, {@code false} otherwise
     */
    @Override
    public boolean canCaptureConcurrently() {
        return this.codec.canCaptureConcurrently();
    }

    /**
     * Writes every value of the column, in index order: the value count, then each value through the codec.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        writer.writeInt(this.values.length);

        for (int index = 0; index < this.values.length; index++) {
            this.codec.writeValue(writer, this.get(index));
        }
    }

    /**
     * Reads every value of the column back, replacing the current values; counts one write.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early, holds another number of values or a value the codec does not read
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        reader.readLength(this.values.length);

        for (int index = 0; index < this.values.length; index++) {
            this.values[index] = this.codec.readValue(reader);
        }

        this.recordWrite();
    }
}
