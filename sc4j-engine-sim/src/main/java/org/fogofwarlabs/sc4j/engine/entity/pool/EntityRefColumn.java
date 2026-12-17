package org.fogofwarlabs.sc4j.engine.entity.pool;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.column.Column;
import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.entity.Entity;
import org.fogofwarlabs.sc4j.engine.entity.EntityKind;
import org.fogofwarlabs.sc4j.engine.entity.EntityRef;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.Arrays;

/**
 * Holds one reference per entity to an entity of the pool of a target kind. A value is the encoded reference ({@link EntityRef#encode()}); a
 * reference to a freed entity or a reused slot reads as {@code null}.
 * <p>
 * The column is bound to the pool of its target kind before use ({@link #bind}). Reads and writes allocate nothing. The target pool's scope
 * comes no later than the column's ({@link EntityLinkColumn}).
 *
 * @param <E> the entity type of the target kind
 */
public final class EntityRefColumn<E extends Entity> extends Column implements EntityLinkColumn {
    /**
     * Creates a {@link ColumnKey} instance of a reference column.
     *
     * @param <E>    the entity type of the target kind
     * @param name   the column name, for diagnostics
     * @param target the kind of the referenced entities
     * @param reset  what happens to the value when the slot is allocated again
     * @return the created {@link ColumnKey} instance
     */
    @SuppressWarnings("unchecked")
    public static <E extends Entity> @NotNull ColumnKey<EntityRefColumn<E>> key(@NotNull String name, @NotNull EntityKind<E> target,
                                                                                @NotNull ColumnReset reset) {
        // Every column the key creates is an EntityRefColumn of the target kind's entity type.
        Class<EntityRefColumn<E>> columnType = (Class<EntityRefColumn<E>>) (Class<?>) EntityRefColumn.class;

        return ColumnKey.of(name, columnType, reset, (key, length) -> new EntityRefColumn<>(key, target, length));
    }

    private final @NotNull EntityKind<E> target;

    private long @NotNull [] values;

    private @Nullable EntityPool<E> pool;

    private EntityRefColumn(@NotNull ColumnKey<EntityRefColumn<E>> key, @NotNull EntityKind<E> target, int length) {
        super(key);

        this.target = target;

        this.values = new long[length];

        this.pool = null;
    }

    /**
     * @return the kind of the referenced entities
     */
    @Override
    public @NotNull EntityKind<E> getTarget() {
        return this.target;
    }

    /**
     * @return the number of values, the highest entity index of the pool plus one
     */
    @Override
    public int getLength() {
        return this.values.length;
    }

    /**
     * Returns the referenced entity of one entity.
     *
     * @param index the entity index
     * @return the referenced entity, or {@code null} if there is none or it is freed
     * @throws IllegalStateException if the column is not bound
     */
    public @Nullable E get(int index) {
        return this.requirePool().resolveEncoded(this.values[index]);
    }

    /**
     * Sets the referenced entity of one entity.
     *
     * @param index  the entity index
     * @param entity the referenced entity of the target pool, or {@code null} for none
     * @throws IllegalStateException if the column is not bound
     */
    public void set(int index, @Nullable E entity) {
        this.values[index] = this.requirePool().encodeRef(entity);

        this.recordWrite();
    }

    /**
     * Returns the stored encoded reference of one entity.
     *
     * @param index the entity index
     * @return the encoded reference, {@link EntityRef#NONE} for none
     */
    public long getEncoded(int index) {
        return this.values[index];
    }


    /**
     * Binds the column to the pool of its target kind. The game binds the reference columns of its pools; a system binds those of its private
     * pools.
     *
     * @param targetPool the pool of the referenced entities
     * @throws IllegalStateException if the column is bound to another pool
     */
    @ApiStatus.Internal
    public void bind(@NotNull EntityPool<E> targetPool) {
        if (this.pool != null && this.pool != targetPool) {
            throw Exceptions.newIllegalStateException("The reference column {0} is bound to another pool.", this.getKey());
        }

        this.pool = targetPool;
    }

    /**
     * Sets the value of one entity to the column default.
     * <p>
     * The default is no reference.
     *
     * @param index the entity index
     */
    @Override
    public void reset(int index) {
        this.values[index] = EntityRef.NONE;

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
            Arrays.fill(this.values, previousLength, length, EntityRef.NONE);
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
        hash.mixLong(this.values[index]);
    }

    /**
     * Mixes the values of consecutive entities into the hash, in index order.
     * <p>
     * Mixes the values of the range as a whole ({@link StateHash#mixLongs}).
     *
     * @param hash  the hash being computed
     * @param start the index of the first entity
     * @param end   the index after the last entity
     */
    @Override
    public void contributeStateHash(@NotNull StateHash hash, int start, int end) {
        hash.mixLongs(this.values, start, end);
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
        writer.writeLongs(this.values);
    }

    /**
     * Reads every value of the column back, replacing the current values; counts one write.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early or holds another number of values
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        reader.readLongs(this.values);

        this.recordWrite();
    }

    private @NotNull EntityPool<E> requirePool() {
        EntityPool<E> bound = this.pool;

        if (bound == null) {
            throw Exceptions.newIllegalStateException("The reference column {0} is not bound to its pool.", this.getKey());
        }

        return bound;
    }

    /**
     * @return the column name and the target kind, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        return this.getKey() + " -> " + this.target;
    }
}
