package org.fogofwarlabs.sc4j.engine.entity.pool;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.column.Column;
import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.entity.Entity;
import org.fogofwarlabs.sc4j.engine.entity.EntityKind;
import org.fogofwarlabs.sc4j.engine.entity.EntityRef;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.Arrays;

/**
 * Holds one reference per entity to an entity of the pool of a target kind: the one storage of entity references in the state. A value is the
 * encoded reference in its {@code long} form ({@link EntityRef#encode()}), so the hash and the snapshot of the column hold slot and generation,
 * and a reference whose entity was freed since, or whose slot was reused, reads as {@code null}.
 * <p>
 * The game binds the column to the pool of its target kind once every pool exists, before the systems are attached; a pool a system keeps
 * itself binds the columns it creates the same way ({@link #bind}). Reads and writes allocate nothing.
 *
 * @param <E> the entity type of the target kind
 */
public final class EntityRefColumn<E extends Entity> extends Column {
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
     * @return the referenced entity, or {@code null} if there is none or it was freed since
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
     * Returns the encoded reference of one entity as it is stored, for a codec or a view of the column in another layout.
     *
     * @param index the entity index
     * @return the encoded reference, {@link EntityRef#NONE} for none
     */
    public long getEncoded(int index) {
        return this.values[index];
    }


    /**
     * Binds the column to the pool of its target kind. The game binds the reference columns of its pools when it is created; a system binds the
     * reference columns of a private pool it creates.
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
     * Sets the value of one entity to no reference.
     *
     * @param index the entity index
     */
    @Override
    public void reset(int index) {
        this.values[index] = EntityRef.NONE;

        this.recordWrite();
    }

    /**
     * Changes the number of entries of a pool column when its pool changes its capacity (a growable pool grows, or reads a snapshot of another
     * capacity): the entries both lengths have keep their values, the added entries get the column default; counts one write.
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
     * Mixes the encoded reference of one entity into the hash.
     *
     * @param hash  the hash being computed
     * @param index the entity index
     */
    @Override
    public void contributeStateHash(@NotNull StateHash hash, int index) {
        hash.mixLong(this.values[index]);
    }

    /**
     * Writes every encoded reference of the column, in index order.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        writer.writeLongs(this.values);
    }

    /**
     * Reads every encoded reference of the column back, replacing the current values; counts one write.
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
