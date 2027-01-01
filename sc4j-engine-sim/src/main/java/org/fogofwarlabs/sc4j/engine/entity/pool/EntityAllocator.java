package org.fogofwarlabs.sc4j.engine.entity.pool;

import org.fogofwarlabs.sc4j.engine.column.Column;
import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.entity.Entity;
import org.fogofwarlabs.sc4j.engine.entity.EntityFactory;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.List;

/**
 * Changes which slots of one entity pool are allocated; {@link EntityPool} is the read view. The game creates one allocator per entity kind
 * and hands it once to the kind's owner ({@link Game#claimAllocator}). A system with a private pool creates
 * its own allocator. The operations follow the pool's lifecycle ({@link EntityPool}).
 * <p>
 * The operations leave the free-list links of the slot to the policy ({@link SlotPolicy}, link contract); only {@link #clear()} unlinks every
 * index and {@link #restoreFree} links one. A pool outside a game declares the columns its policy uses with the constructor's column keys
 * ({@link SlotPolicy#onColumnsCreated}).
 * <p>
 * The allocator writes and reads the pool's part of a state snapshot.
 *
 * @param <E> the entity type
 */
public final class EntityAllocator<E extends Entity> implements SnapshotContributor {
    private final @NotNull EntityPool<E> pool;

    /**
     * Creates an {@link EntityAllocator} instance over a new pool of a fixed capacity with one-based indices, without scratch slot and with every
     * slot free.
     *
     * @param capacity the number of slots, {@code 0} up to {@link EntityPool#MAXIMUM_CAPACITY}
     * @param factory  creates the entity object of each slot
     * @param policy   decides the order of the free slots and the generation rule
     * @param columns  the column keys in declaration order
     * @throws IllegalArgumentException if the capacity is out of range, a column is listed twice or the factory creates an entity with another index
     */
    public EntityAllocator(int capacity,
                           @NotNull EntityFactory<? extends E> factory, @NotNull SlotPolicy policy,
                           @NotNull List<@NotNull ColumnKey<?>> columns) {
        this(capacity, 1, false, factory, policy, PoolGrowth.FIXED, columns);
    }

    /**
     * Creates an {@link EntityAllocator} instance over a new pool without scratch slot and with every slot free.
     *
     * @param capacity  the number of slots, {@code 0} up to {@link EntityPool#MAXIMUM_CAPACITY}
     * @param indexBase the index of the first slot's entity, {@code 0} or {@code 1}
     * @param factory   creates the entity object of each slot
     * @param policy    decides the order of the free slots and the generation rule
     * @param growth    decides how the pool grows, {@link PoolGrowth#FIXED} for a pool that never grows
     * @param columns   the column keys in declaration order
     * @throws IllegalArgumentException if the capacity, the index base or the columns are invalid, or an entity gets another index
     */
    public EntityAllocator(int capacity, int indexBase,
                           @NotNull EntityFactory<? extends E> factory, @NotNull SlotPolicy policy, @NotNull PoolGrowth growth,
                           @NotNull List<@NotNull ColumnKey<?>> columns) {
        this(capacity, indexBase, false, factory, policy, growth, columns);
    }

    /**
     * Creates an {@link EntityAllocator} instance over a new pool with every slot free.
     *
     * @param capacity    the number of slots, {@code 0} up to {@link EntityPool#MAXIMUM_CAPACITY}
     * @param indexBase   the index of the first slot's entity, {@code 0} or {@code 1}
     * @param scratchSlot {@code true} for a pool with a scratch slot ({@link EntityPool#acquireScratch()}), which is one-based
     * @param factory     creates the entity object of each slot and of the scratch slot
     * @param policy      decides the order of the free slots and the generation rule
     * @param growth      decides how the pool grows, {@link PoolGrowth#FIXED} for a pool that never grows
     * @param columns     the column keys in declaration order
     * @throws IllegalArgumentException if the capacity, the index base, the scratch slot or the columns are invalid, or an entity gets another index
     */
    public EntityAllocator(int capacity, int indexBase, boolean scratchSlot,
                           @NotNull EntityFactory<? extends E> factory, @NotNull SlotPolicy policy, @NotNull PoolGrowth growth,
                           @NotNull List<@NotNull ColumnKey<?>> columns) {
        this.pool = new EntityPool<>(capacity, indexBase, scratchSlot, factory, policy, growth, columns);
    }

    /**
     * @return the pool whose slots this allocator changes
     */
    public @NotNull EntityPool<E> getPool() {
        return this.pool;
    }


    /**
     * Allocates the first free slot: grows the pool by its growth when no slot is free ({@link #grow()}), advances the slot's generation with
     * {@link GenerationTiming#ON_INITIALIZE}, then commits it.
     *
     * @return the allocated entity, or {@code null} if the free list is empty and the pool does not grow
     * @throws IllegalStateException if the first free slot is retired, or is allocated and the policy refuses it ({@link AllocatedSlotRule})
     */
    public @Nullable E allocate() {
        return this.pool.allocate();
    }

    /**
     * Grows the pool once by its growth ({@link PoolGrowth#getGrownCapacity}): the added slots get new entities from the factory and the column
     * defaults, and the policy links them into the free list ({@link SlotPolicy#append}). An owner that allocates in two steps calls this when no
     * slot is free ({@link EntityPool#findFirstFree()}).
     *
     * @return {@code true} if the pool grew, {@code false} if its growth adds no slot
     * @throws IllegalStateException if the growth exceeds {@link EntityPool#MAXIMUM_CAPACITY}
     */
    public boolean grow() {
        return this.pool.grow();
    }

    /**
     * Grows the pool to a capacity: the added slots get new entities from the factory and the column defaults, and the policy links them into
     * the free list ({@link SlotPolicy#append}). The pool's growth only decides whether the pool accepts the request
     * ({@link PoolGrowth#acceptsRequests()}).
     *
     * @param capacity the capacity after the growth, above the current capacity, up to {@link EntityPool#MAXIMUM_CAPACITY}
     * @throws IllegalArgumentException if the capacity is not above the current capacity or exceeds {@link EntityPool#MAXIMUM_CAPACITY}
     * @throws IllegalStateException    if the pool's growth accepts no requests ({@link PoolGrowth#acceptsRequests()})
     */
    public void grow(int capacity) {
        this.pool.grow(capacity);
    }

    /**
     * Advances the generation of the first free slot before its commit.
     *
     * @param entity the entity of the first free slot
     * @throws IllegalArgumentException if the entity does not belong to the pool
     * @throws IllegalStateException    if generations advance on free, or the entity is retired, not the first free slot, or allocated and refused
     */
    public void advanceGeneration(@NotNull E entity) {
        this.pool.advanceGeneration(entity);
    }

    /**
     * Commits the allocation of the initialized first free slot: the policy unlinks it from the free list, the slot is marked allocated and
     * linked after the last used slot, and its {@link ColumnReset#ON_ALLOCATE} columns are reset. An already
     * allocated slot keeps its place among the used slots ({@link AllocatedSlotRule#REUSE}).
     *
     * @param entity the entity of the first free slot
     * @throws IllegalArgumentException if the entity does not belong to the pool
     * @throws IllegalStateException    if the entity is not the first free slot, or is retired, or is allocated and the policy refuses it
     */
    public void commit(@NotNull E entity) {
        this.pool.commit(entity);
    }

    /**
     * Frees the slot of an allocated entity.
     *
     * @param entity the allocated entity of the pool
     * @throws IllegalArgumentException if the entity does not belong to the pool
     * @throws IllegalStateException    if the slot is already free
     */
    public void free(@NotNull E entity) {
        this.pool.free(entity);
    }

    /**
     * Retires the slot of an allocated entity until {@link #release}. The slot leaves the used slots and is not allocated: no iteration of the
     * used slots visits it and no reference resolves to it. Its generation advances with {@link GenerationTiming#ON_FREE}, and it is linked
     * after the last retired slot. Entity fields and columns keep their values.
     *
     * @param entity the allocated entity of the pool
     * @throws IllegalArgumentException if the entity does not belong to the pool
     * @throws IllegalStateException    if the slot is not allocated
     */
    public void retire(@NotNull E entity) {
        this.pool.retire(entity);
    }

    /**
     * Releases a retired slot: it leaves the retired slots and the policy links it into the free list. The generation is not advanced again.
     *
     * @param entity the retired entity of the pool
     * @throws IllegalArgumentException if the entity does not belong to the pool
     * @throws IllegalStateException    if the slot is not retired
     */
    public void release(@NotNull E entity) {
        this.pool.release(entity);
    }

    /**
     * Frees every slot without the policy, for a restore: every slot is free, not retired and has generation {@code 0}, and the free, used and
     * retired lists are empty. Entity fields and column values keep their values; the scratch slot is released with its column entries at their
     * defaults. The caller then marks the allocated slots ({@link #restoreAllocated}) and links the free slots ({@link #restoreFree}).
     */
    public void clear() {
        this.pool.clear();
    }

    /**
     * Sets the generation of a slot, for a restore.
     *
     * @param index      the entity index, the index base up to the base plus the capacity minus one
     * @param generation the generation
     */
    public void setGeneration(int index, int generation) {
        this.pool.setGeneration(index, generation);
    }

    /**
     * Marks a slot allocated, for a restore: the slot is linked after the last used slot; the free list, generation and columns stay.
     *
     * @param index the entity index, the index base up to the base plus the capacity minus one
     * @throws IllegalStateException if the slot is already allocated
     */
    public void restoreAllocated(int index) {
        this.pool.restoreAllocated(index);
    }

    /**
     * Links a free slot after the last free slot, for a restore; the used list, generation and columns stay.
     *
     * @param index the entity index, the index base up to the base plus the capacity minus one
     * @throws IllegalStateException if the slot is allocated or retired
     */
    public void restoreFree(int index) {
        this.pool.restoreFree(index);
    }

    /**
     * Tests whether this part can write its state concurrently with the other parts of its game that answer {@code true}
     * ({@link StateSnapshotBuffer#capture}). Such a part's {@link #writeSnapshot} only reads, or changes
     * only state that no other part's {@link #writeSnapshot}, {@link StateHashContributor#contributeStateHash} or
     * getter reads, and writes the same values on any thread. It never runs while the game runs a tick or while the same part writes its state for
     * another capture. A part made of other contributors answers for them too ({@link SnapshotContributor#isConcurrentCaptureReady}). A part that
     * answers {@code false} is written alone, after every part before it and before every part after it, as a single writer writes it.
     * <p>
     * The pool answers: every entity it created and every column the snapshot holds must be ready ({@link Entity#canCaptureConcurrently()},
     * {@link Column#canCaptureConcurrently()}).
     *
     * @return {@code true} if this part can write its state concurrently with other parts, {@code false} otherwise
     */
    @Override
    public boolean canCaptureConcurrently() {
        return this.pool.canCaptureConcurrently();
    }

    /**
     * Writes this part of the simulation state: the pool's capacity, the allocation and retired flags and generations, the free, used and
     * retired slot lists, every entity in slot order, then the columns that are not local. The scratch entity is not written; its column entries
     * are written at their defaults.
     *
     * @param writer the writer of the snapshot
     * @throws IllegalStateException if the scratch slot is held ({@link EntityPool#acquireScratch()})
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        this.pool.writeSnapshot(writer);
    }

    /**
     * Reads this part of the simulation state back, replacing the current values: the pool's slot state, every entity and the columns that are
     * not local; the local columns keep their values. A growable pool takes the snapshot's capacity. The scratch slot is released with its column
     * entries at their defaults, and after a capacity change the capacity listeners are notified.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early or holds another capacity than a fixed pool's, another column or an unknown reference
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        this.pool.readSnapshot(reader);
    }
}
