package org.fogofwarlabs.sc4j.engine.entity.pool;

import org.jetbrains.annotations.NotNull;

/**
 * Listens to capacity changes of a pool ({@link EntityPool#addCapacityListener}), for arrays sized by the capacity. The pool notifies after a
 * growth, once the added slots are in the free list, and after a snapshot restore that changed the capacity, before the systems read their
 * snapshot parts. A growth only adds slots; a restore may also shrink the capacity.
 * <p>
 * Determinism contract: a listener changes only its own state that follows the capacity. The pool notifies in registration order.
 */
@FunctionalInterface
public interface PoolCapacityListener {
    /**
     * Called after the capacity of a pool changed.
     *
     * @param pool             the pool, with its new capacity ({@link EntityPool#getCapacity()})
     * @param previousCapacity the capacity before the change
     */
    void onCapacityChanged(@NotNull EntityPool<?> pool, int previousCapacity);
}
