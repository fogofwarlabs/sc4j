package org.fogofwarlabs.sc4j.engine.entity.pool;

/**
 * Decides what an {@link EntityPool} does when the first free slot, the one the next allocation takes, is already allocated: a slot that a
 * game's own memory write linked into the free list, which the policy keeps ({@link SlotPolicy}, link contract). The policy of the pool chooses
 * it ({@link SlotPolicy#getAllocatedSlotRule()}). A first free slot that is retired ({@link EntityAllocator#retire}) is refused under either rule.
 */
public enum AllocatedSlotRule {
    /**
     * The allocation fails with an {@link IllegalStateException}: the free list hands out free slots only. The engine default.
     */
    REFUSE,
    /**
     * The allocation hands the slot out again, for a game whose free list external writes change: the policy unlinks it from the free list
     * ({@link SlotPolicy#unlink}), it stays allocated in its place among the used slots, so the allocated count stays, its generation advances
     * (with {@link GenerationTiming#ON_INITIALIZE} before the commit as for every allocation, with {@link GenerationTiming#ON_FREE} at the
     * commit, since the slot was not freed) and its {@link org.fogofwarlabs.sc4j.engine.column.ColumnReset#ON_ALLOCATE} columns reset. A
     * reference to its previous use resolves to nothing.
     */
    REUSE
}
