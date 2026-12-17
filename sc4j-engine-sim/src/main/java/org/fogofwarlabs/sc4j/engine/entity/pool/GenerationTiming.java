package org.fogofwarlabs.sc4j.engine.entity.pool;

/**
 * Decides when an {@link EntityPool} advances the generation of a slot. The pool's policy chooses the timing
 * ({@link SlotPolicy#getGenerationTiming()}) and the next value ({@link SlotPolicy#advanceGeneration(int)}).
 */
public enum GenerationTiming {
    /**
     * {@link EntityAllocator#free}, {@link EntityAllocator#retire} and a commit that hands out an allocated slot again
     * ({@link AllocatedSlotRule#REUSE}) advance the generation; a reference kept after the free resolves to nothing. The engine default.
     */
    ON_FREE,
    /**
     * The allocating system advances the generation of the first free slot with {@link EntityPool#advanceGeneration} after initializing
     * the slot and before {@link EntityPool#commit}; {@link EntityPool#allocate()} does both. A release keeps the generation. A failed
     * initialization after the advance leaves the advanced generation on the free slot.
     */
    ON_INITIALIZE
}
