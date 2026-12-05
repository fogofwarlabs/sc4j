package org.fogofwarlabs.sc4j.engine.entity.pool;

import org.jetbrains.annotations.NotNull;

/**
 * Hears the changes of a pool's capacity: a part of the game that sizes arrays of its own by the capacity, such as a system with per-slot state,
 * registers when it attaches ({@link EntityPool#addCapacityListener}) and resizes its arrays to the new capacity. The pool notifies after a growth,
 * once the added slots are linked into the free list, and after a snapshot restore that changed the capacity, once the pool is read and before the
 * systems read their own parts of the snapshot. A growth only adds slots; a restore may also drop slots above a smaller capacity.
 * <p>
 * Determinism contract: a listener changes only state of its own that follows the capacity, and the pool notifies in registration order.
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
