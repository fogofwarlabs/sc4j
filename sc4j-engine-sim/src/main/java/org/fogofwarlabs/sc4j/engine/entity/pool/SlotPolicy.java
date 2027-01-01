package org.fogofwarlabs.sc4j.engine.entity.pool;

import org.fogofwarlabs.sc4j.engine.column.ColumnTable;
import org.jetbrains.annotations.NotNull;

/**
 * Decides the order of the free slots of a pool and its generation rule. An allocation always takes the first free slot; the policy decides
 * which slot that is by where it links and unlinks slots, and when and to which value a slot's generation advances.
 * <p>
 * Determinism contract: a policy depends only on its arguments and the list and draws no random value. A policy shared between games keeps no
 * state; a policy a pool layout creates for one game ({@link org.fogofwarlabs.sc4j.engine.game.PoolLayout}) may keep the list and write its raw
 * links, which the pool hashes and snapshots.
 * <p>
 * Call order: {@link #onColumnsCreated} and {@link #initialize} once at creation; {@link #unlink} once per committed allocation, before the slot
 * is marked allocated (except a slot reused under {@link AllocatedSlotRule#REUSE}); {@link #release} once per freed slot, after it left the used
 * slots; {@link #append} once per growth ({@link PoolGrowth}). Slots are named by position ({@link SlotList}).
 * <p>
 * A per-game policy may keep columns of the kind ({@link #onColumnsCreated}) that hold link fields of the game's own lists, and read and write
 * them in its calls. The pool hashes, snapshots and resizes them with its other columns. A pool outside a game gets such columns from the column
 * keys its {@link EntityAllocator} is created with.
 * <p>
 * Link contract: the free list and its links belong to the policy. Besides hashing and snapshotting it as is, the pool reads only the first free
 * index ({@link EntityPool#findFirstFree()}, the allocation and the commit, which refuses any other slot) and the next index of a named free slot
 * ({@link EntityPool#findNextFree}). It writes the free list only through this policy, except that {@link EntityAllocator#clear()} unlinks every
 * index, {@link EntityAllocator#restoreFree} links an index after the last, a growth adds unlinked indices before {@link #append}, and a
 * snapshot restore replaces the list. The commit, free, retire and release leave the slot's links to the policy, so a policy may keep another
 * list of its own in the links of allocated or retired slots. A free slot the policy does not link is not allocated until it is linked again.
 * An allocated slot that becomes the first free slot is refused or handed out again by {@link #getAllocatedSlotRule()}; a retired one is
 * refused under either rule.
 */
public interface SlotPolicy {
    /**
     * @return when the pool advances the generation of a slot; {@link GenerationTiming#ON_FREE} by default
     */
    default @NotNull GenerationTiming getGenerationTiming() {
        return GenerationTiming.ON_FREE;
    }

    /**
     * @return what the pool does when the first free slot is already allocated; {@link AllocatedSlotRule#REFUSE} by default
     */
    default @NotNull AllocatedSlotRule getAllocatedSlotRule() {
        return AllocatedSlotRule.REFUSE;
    }

    /**
     * Returns the generation that follows a generation. The pool keeps all {@code 32} bits of the result
     * ({@link org.fogofwarlabs.sc4j.engine.entity.EntityRef#encode()}). By default the generation counts up by one.
     *
     * @param generation the current generation
     * @return the next generation
     */
    default int advanceGeneration(int generation) {
        return generation + 1;
    }


    /**
     * Called when the columns of a new pool are created with their defaults, before {@link #initialize}. A per-game policy may keep columns
     * ({@link ColumnTable#get}) and use them, indexed by entity index, in its later calls; the column objects stay the same when the pool grows.
     * By default nothing happens.
     *
     * @param columns the columns of the pool, the definition's columns of the kind and then the declared ones
     */
    default void onColumnsCreated(@NotNull ColumnTable columns) {
    }

    /**
     * Links every slot of a new pool into the empty free list.
     *
     * @param freeSlots the empty free list
     * @param capacity  the pool capacity; the slots are {@code 1} up to it
     */
    void initialize(@NotNull SlotList freeSlots, int capacity);

    /**
     * Unlinks the first free slot when an allocation commits it. By default the slot is removed from the list and its neighbors are linked.
     *
     * @param freeSlots the free list
     * @param index     the first free slot
     */
    default void unlink(@NotNull SlotList freeSlots, int index) {
        freeSlots.remove(index);
    }

    /**
     * Links a freed slot into the free list.
     *
     * @param freeSlots the free list
     * @param index     the freed slot, not linked
     */
    void release(@NotNull SlotList freeSlots, int index);

    /**
     * Links the slots a growth of the pool adds into the free list ({@link PoolGrowth}). By default they are linked after the last free slot, in
     * ascending order.
     *
     * @param freeSlots  the free list
     * @param firstIndex the first added slot, the previous capacity plus one
     * @param lastIndex  the last added slot, the new capacity
     */
    default void append(@NotNull SlotList freeSlots, int firstIndex, int lastIndex) {
        for (int index = firstIndex; index <= lastIndex; index++) {
            freeSlots.addLast(index);
        }
    }
}
