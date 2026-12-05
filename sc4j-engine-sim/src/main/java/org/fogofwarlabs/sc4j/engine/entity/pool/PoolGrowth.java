package org.fogofwarlabs.sc4j.engine.entity.pool;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

/**
 * Decides how a pool grows while its game runs: a game whose own lists of a kind grow at run time keeps those entities in a growable pool instead of
 * reserving the largest capacity up front ({@link org.fogofwarlabs.sc4j.engine.game.PoolLayout#createGrowth}). A pool grows when an allocation finds
 * no free slot ({@link EntityAllocator#allocate()}), when its owner asks for one growth ({@link EntityAllocator#grow()}) or when its owner asks for a
 * capacity ({@link EntityAllocator#grow(int)}), for a game whose own lists grow by a count it computes; the added slots get new entities from the
 * pool's factory and the column defaults, and the slot policy links them into the free list ({@link SlotPolicy#append}). The capacity is part of the
 * pool's state hash and snapshot; a snapshot restores the capacity it was taken with.
 * <p>
 * The columns and the entities of a pool grow with it, and a part of the game that sizes arrays of its own by the capacity follows every growth and
 * every restored capacity through a capacity listener ({@link PoolCapacityListener}); the standard systems do. A pool layout creates the growth of
 * each game ({@link org.fogofwarlabs.sc4j.engine.game.PoolLayout#createGrowth}), so a growth may read the state of a system of its game.
 * <p>
 * Determinism contract: the grown capacity depends only on the current capacity and on game state that the game hashes and snapshots.
 */
@FunctionalInterface
public interface PoolGrowth {
    /**
     * A pool that never grows: the engine default.
     */
    @NotNull PoolGrowth FIXED = capacity -> capacity;

    /**
     * A pool that grows only to the capacities its owner asks for ({@link EntityAllocator#grow(int)}): an allocation that finds no free slot does
     * not grow it.
     */
    @NotNull PoolGrowth ON_REQUEST = capacity -> capacity;

    /**
     * Creates a {@link PoolGrowth} instance that adds a fixed number of slots per growth, up to a largest capacity.
     *
     * @param step            the slots one growth adds, at least {@code 1}
     * @param maximumCapacity the largest capacity, up to {@link EntityPool#MAXIMUM_CAPACITY}
     * @return the created {@link PoolGrowth} instance
     * @throws IllegalArgumentException if the step is below {@code 1} or the largest capacity is out of range
     */
    static @NotNull PoolGrowth ofStep(int step, int maximumCapacity) {
        if (step < 1) {
            throw Exceptions.newIllegalArgumentException("The pool growth step {0} is below 1.", step);
        }

        if (maximumCapacity < 0 || maximumCapacity > EntityPool.MAXIMUM_CAPACITY) {
            throw Exceptions.newIllegalArgumentException("The largest pool capacity must be 0..{0}: {1}",
                                                         EntityPool.MAXIMUM_CAPACITY, maximumCapacity);
        }

        return capacity -> (int) Math.max(capacity, Math.min(maximumCapacity, (long) capacity + step));
    }

    /**
     * Returns the capacity of a pool after one growth.
     *
     * @param capacity the current capacity
     * @return the capacity after the growth, up to {@link EntityPool#MAXIMUM_CAPACITY}; the current capacity or less if the pool does not grow by itself
     */
    int getGrownCapacity(int capacity);
}
