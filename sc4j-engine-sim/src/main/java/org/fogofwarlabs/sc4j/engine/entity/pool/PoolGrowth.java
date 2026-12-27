package org.fogofwarlabs.sc4j.engine.entity.pool;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.game.PoolLayout;
import org.jetbrains.annotations.NotNull;

/**
 * Decides how a pool grows while its game runs. A pool layout creates the growth of each game
 * ({@link PoolLayout#createGrowth}). A pool grows when an allocation finds no free slot
 * ({@link EntityAllocator#allocate()}) or when its owner asks for one growth ({@link EntityAllocator#grow()}) or a capacity
 * ({@link EntityAllocator#grow(int)}). The added slots get new entities from the pool's factory and the column defaults, and the slot policy
 * links them into the free list ({@link SlotPolicy#append}). The capacity is part of the pool's state hash and snapshot.
 * <p>
 * The pool's columns and entities grow with it; other arrays sized by the capacity follow through a {@link PoolCapacityListener}.
 * <p>
 * Determinism contract: the grown capacity depends only on the current capacity and on simulation state that the game hashes and snapshots.
 */
@FunctionalInterface
public interface PoolGrowth {
    /**
     * A pool that never grows: the engine default. It accepts no requests ({@link #acceptsRequests()}).
     */
    @NotNull PoolGrowth FIXED = new PoolGrowth() {
        @Override
        public int getGrownCapacity(int capacity) {
            return capacity;
        }

        @Override
        public boolean acceptsRequests() {
            return false;
        }
    };

    /**
     * A pool that grows only to the capacities its owner asks for ({@link EntityAllocator#grow(int)}), not on an allocation without a free slot.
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
     * @return the grown capacity, at most {@link EntityPool#MAXIMUM_CAPACITY}, or at most the current one if the pool does not grow by itself
     */
    int getGrownCapacity(int capacity);

    /**
     * Checks whether the pool grows to the capacities its owner asks for ({@link EntityAllocator#grow(int)}) and takes the capacity of a snapshot
     * it reads. A growth that accepts no requests keeps the pool's capacity fixed: the pool does not grow by itself either, whatever
     * {@link #getGrownCapacity} returns.
     * <p>
     * The default returns {@code true}.
     *
     * @return {@code true} if the pool accepts requests for a capacity, {@code false} if its capacity is fixed
     */
    default boolean acceptsRequests() {
        return true;
    }
}
