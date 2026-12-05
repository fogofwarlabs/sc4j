package org.fogofwarlabs.sc4j.engine.entity.pool;

import org.fogofwarlabs.sc4j.engine.column.ColumnTable;
import org.jetbrains.annotations.NotNull;

/**
 * Decides the order of the free slots of a pool and its generation rule: an allocation always takes the first free slot, so the policy decides which
 * slot that is by where it links and unlinks the slots, and it decides when and to which value a slot's generation advances.
 * <p>
 * Determinism contract: a policy depends only on its arguments and the list; it draws no random value. A policy the definition shares between its
 * games keeps no state of its own; a policy a pool layout creates for one game ({@link org.fogofwarlabs.sc4j.engine.game.PoolLayout}) may keep the
 * list it is given and write its raw links, which the pool hashes and snapshots with the list. The pool calls {@link #onColumnsCreated} and then
 * {@link #initialize} once, when it is created, {@link #unlink} once per committed allocation, before the slot is marked allocated (a slot handed out
 * again under {@link AllocatedSlotRule#REUSE} is allocated already), {@link #release} once per freed slot, after the slot was unlinked from the used
 * slots, and {@link #append} once per growth of a growable pool ({@link PoolGrowth}). The slots are named by their position ({@link SlotList}).
 * <p>
 * Link fields of the entities that a game's own memory writes reach, such as the next and previous entity of a list in the game's own index form,
 * live in columns the game's systems declare for the kind: a per-game policy keeps those columns ({@link #onColumnsCreated}) and reads and writes
 * them in its calls, for example to take the next head of the free list from the link a memory write changed. The pool hashes and snapshots them
 * with its other columns, and a growth resizes them. A pool outside a game, such as a system's private pool or the pool of a test, gets such
 * columns from the column keys its {@link EntityAllocator} is created with.
 * <p>
 * Link contract: the free list and its links belong to the policy. Apart from the state hash and the snapshot, which take the first and last index,
 * the size and every link as they are, without checking them, the pool reads of the free list only its first index, the slot the next allocation
 * takes ({@link EntityPool#getFirstFree()}, the allocation and the commit, which refuses any other slot), and the next index of a free slot a caller
 * names ({@link EntityPool#getNextFree}); it never reads the last index, the size, the previous indices or the links of an allocated or retired
 * slot. It writes the free list only through this policy's calls, except that {@link EntityAllocator#clear()} unlinks every index (allocated ones
 * too), {@link EntityAllocator#restoreFree} links an index after the last index, a growth adds indices that are not linked before
 * {@link #append} and a restored snapshot replaces the list. The commit, the free, the retire and the release leave the links of the slot to the
 * policy: the links an allocated or retired slot has in the free list are the ones the policy left there, so a policy may keep another list of
 * its own in them, such as the active list of a game's memory layout. A free slot the policy does not link stays free and is not allocated until
 * the policy links it again. An allocated slot a game's memory write links into the free list is refused when it becomes the first free slot, or
 * handed out again, as the policy's rule says ({@link #getAllocatedSlotRule()}); a retired slot there is refused under either rule.
 */
public interface SlotPolicy {
    /**
     * @return when the pool advances the generation of a slot; {@link GenerationTiming#ON_FREE} by default
     */
    default @NotNull GenerationTiming getGenerationTiming() {
        return GenerationTiming.ON_FREE;
    }

    /**
     * @return what the pool does when the first free slot is already allocated, a slot a game's memory write linked into the free list; {@link AllocatedSlotRule#REFUSE} by default
     */
    default @NotNull AllocatedSlotRule getAllocatedSlotRule() {
        return AllocatedSlotRule.REFUSE;
    }

    /**
     * Returns the generation that follows a generation; the pool keeps all {@code 32} bits of the result, which an encoded reference holds
     * ({@link org.fogofwarlabs.sc4j.engine.entity.EntityRef#encode()}). By default the generation counts up by one.
     *
     * @param generation the current generation
     * @return the next generation
     */
    default int advanceGeneration(int generation) {
        return generation + 1;
    }


    /**
     * Called when the columns of a new pool are created with their defaults, before {@link #initialize}: a policy that a pool layout creates for one
     * game may keep the columns, or the columns of the keys it reads ({@link ColumnTable#get}), and read and write their values, indexed by entity
     * index, in its later calls. The column objects stay the same when the pool grows. By default nothing happens.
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
     * Unlinks the first free slot when an allocation commits it. By default the slot is removed from the list and its
     * neighbors are linked to each other.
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
     * ascending order; a policy whose game puts a grown list in front of the free list makes the first added slot the head of the free list.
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
