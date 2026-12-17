package org.fogofwarlabs.sc4j.engine.entity.pool;

/**
 * Decides what an {@link EntityPool} does when the first free slot, the one the next allocation takes, is already allocated because the free
 * list links it ({@link SlotPolicy}, link contract). The pool's policy chooses the rule ({@link SlotPolicy#getAllocatedSlotRule()}). A retired
 * first free slot ({@link EntityAllocator#retire}) is refused under either rule.
 */
public enum AllocatedSlotRule {
    /**
     * The allocation fails with an {@link IllegalStateException}. The engine default.
     */
    REFUSE,
    /**
     * The allocation hands the slot out again. The policy unlinks it from the free list ({@link SlotPolicy#unlink}); it keeps its place among
     * the used slots and the allocated count stays. Its generation advances (with {@link GenerationTiming#ON_INITIALIZE} before the commit,
     * with {@link GenerationTiming#ON_FREE} at the commit) and its {@link org.fogofwarlabs.sc4j.engine.column.ColumnReset#ON_ALLOCATE} columns
     * reset. A reference to its previous use resolves to nothing.
     */
    REUSE
}
