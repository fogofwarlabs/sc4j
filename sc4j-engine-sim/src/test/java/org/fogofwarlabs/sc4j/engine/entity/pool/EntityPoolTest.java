package org.fogofwarlabs.sc4j.engine.entity.pool;

import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.column.ColumnTable;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.entity.*;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Tests the {@link EntityPool} lifecycle: slot order, allocation, generations, references, restore, column resets, growth, the free-list link
 * contract and the scratch slot.
 */
final class EntityPoolTest {
    private static final @NotNull ColumnKey<IntColumn> RESET_COLUMN = ColumnKey.ofInt("energy", 50, ColumnReset.ON_ALLOCATE);
    private static final @NotNull ColumnKey<IntColumn> KEPT_COLUMN = ColumnKey.ofInt("history", -1, ColumnReset.KEEP);
    private static final @NotNull ColumnKey<IntColumn> LOCAL_COLUMN = ColumnKey.ofInt("mark", 0, ColumnReset.KEEP).withScope(StateScope.LOCAL);
    private static final @NotNull List<@NotNull ColumnKey<?>> MARKER_COLUMNS = List.of(RESET_COLUMN, KEPT_COLUMN, LOCAL_COLUMN);

    private static final int WRITTEN_ENERGY = 7;
    private static final int WRITTEN_HISTORY = 9;
    private static final int WRITTEN_MARK = 3;

    /**
     * A policy with descending initial slots that reuses the most recently freed slot first and advances the generation by two on
     * initialization.
     */
    private enum InitializeTimedPolicy implements SlotPolicy {
        INSTANCE;

        /**
         * @return when the pool advances the generation of a slot: {@link GenerationTiming#ON_INITIALIZE}
         */
        @Override
        public @NotNull GenerationTiming getGenerationTiming() {
            return GenerationTiming.ON_INITIALIZE;
        }

        /**
         * Returns the generation that follows a generation.
         *
         * @param generation the current generation
         * @return the next generation, two more
         */
        @Override
        public int advanceGeneration(int generation) {
            return generation + 2;
        }

        /**
         * Links every slot of a new pool into the empty free list: descending.
         *
         * @param freeSlots the empty free list
         * @param capacity  the pool capacity; the slots are {@code 1} up to it
         */
        @Override
        public void initialize(@NotNull SlotList freeSlots, int capacity) {
            for (int index = capacity; index >= 1; index--) {
                freeSlots.addLast(index);
            }
        }

        /**
         * Unlinks the first free slot when an allocation commits it: the head moves to the next slot.
         *
         * @param freeSlots the free list
         * @param index     the first free slot
         */
        @Override
        public void unlink(@NotNull SlotList freeSlots, int index) {
            int next = freeSlots.getNext(index);

            freeSlots.setFirst(next);

            if (next == SlotList.NONE) {
                freeSlots.setLast(SlotList.NONE);
            } else {
                freeSlots.setPrevious(next, SlotList.NONE);
            }

            freeSlots.setNext(index, SlotList.NONE);
        }

        /**
         * Links a freed slot into the free list: before the first free slot.
         *
         * @param freeSlots the free list
         * @param index     the freed slot, not linked
         */
        @Override
        public void release(@NotNull SlotList freeSlots, int index) {
            freeSlots.addFirst(index);
        }
    }

    /**
     * A policy that keeps a free list without its last index and an active list, newest first, in the free-list links of the allocated slots. A
     * commit puts the slot in front of the active list, a free puts it right after the free head, and a growth replaces the free list with the
     * added slots.
     */
    private static final class ActiveListPolicy implements SlotPolicy {
        private @Nullable ColumnTable columns;
        private @Nullable SlotList freeSlots;

        private int activeFirst;

        private ActiveListPolicy() {
            this.columns   = null;
            this.freeSlots = null;

            this.activeFirst = SlotList.NONE;
        }

        @Override
        public void onColumnsCreated(@NotNull ColumnTable columns) {
            this.columns = columns;
        }

        @Override
        public void initialize(@NotNull SlotList freeSlots, int capacity) {
            this.freeSlots = freeSlots;

            for (int index = 1; index <= capacity; index++) {
                freeSlots.addLast(index);
            }
        }

        @Override
        public void unlink(@NotNull SlotList freeSlots, int index) {
            int next = freeSlots.getNext(index);

            freeSlots.setFirst(next);

            if (next != SlotList.NONE) {
                freeSlots.setPrevious(next, SlotList.NONE);
            }

            freeSlots.setNext(index, this.activeFirst);
            freeSlots.setPrevious(index, SlotList.NONE);

            if (this.activeFirst != SlotList.NONE) {
                freeSlots.setPrevious(this.activeFirst, index);
            }

            this.activeFirst = index;
        }

        @Override
        public void release(@NotNull SlotList freeSlots, int index) {
            int previous = freeSlots.getPrevious(index);
            int next = freeSlots.getNext(index);
            int head = freeSlots.getFirst();

            if (previous == SlotList.NONE) {
                this.activeFirst = next;
            } else {
                freeSlots.setNext(previous, next);
            }

            if (next != SlotList.NONE) {
                freeSlots.setPrevious(next, previous);
            }

            if (head == SlotList.NONE) {
                freeSlots.setFirst(index);
                freeSlots.setNext(index, SlotList.NONE);
                freeSlots.setPrevious(index, SlotList.NONE);

                return;
            }

            int following = freeSlots.getNext(head);

            freeSlots.setNext(index, following);
            freeSlots.setPrevious(index, head);
            freeSlots.setNext(head, index);

            if (following != SlotList.NONE) {
                freeSlots.setPrevious(following, index);
            }
        }

        @Override
        public void append(@NotNull SlotList freeSlots, int firstIndex, int lastIndex) {
            freeSlots.setFirst(firstIndex);

            for (int index = firstIndex; index <= lastIndex; index++) {
                freeSlots.setNext(index, index < lastIndex ? index + 1 : SlotList.NONE);
                freeSlots.setPrevious(index, index > firstIndex ? index - 1 : SlotList.NONE);
            }
        }

        private @NotNull SlotList requireFreeSlots() {
            SlotList links = this.freeSlots;

            Assertions.assertNotNull(links);

            return links;
        }

        private @NotNull List<Integer> readActive() {
            SlotList links = this.requireFreeSlots();
            List<Integer> indices = new ArrayList<>();

            for (int index = this.activeFirst; index != SlotList.NONE; index = links.getNext(index)) {
                indices.add(index);
            }

            return indices;
        }
    }

    /**
     * A policy whose free list a test writes directly. It links the slots ascending, reuses the most recently freed slot first and has the given
     * generation timing and allocated slot rule.
     */
    private static final class WrittenFreeListPolicy implements SlotPolicy {
        private final @NotNull GenerationTiming generationTiming;
        private final @NotNull AllocatedSlotRule allocatedSlotRule;

        private @Nullable SlotList freeSlots;

        private WrittenFreeListPolicy(@NotNull GenerationTiming generationTiming, @NotNull AllocatedSlotRule allocatedSlotRule) {
            this.generationTiming  = generationTiming;
            this.allocatedSlotRule = allocatedSlotRule;

            this.freeSlots = null;
        }

        @Override
        public @NotNull GenerationTiming getGenerationTiming() {
            return this.generationTiming;
        }

        @Override
        public @NotNull AllocatedSlotRule getAllocatedSlotRule() {
            return this.allocatedSlotRule;
        }

        @Override
        public void initialize(@NotNull SlotList freeSlots, int capacity) {
            this.freeSlots = freeSlots;

            for (int index = 1; index <= capacity; index++) {
                freeSlots.addLast(index);
            }
        }

        @Override
        public void release(@NotNull SlotList freeSlots, int index) {
            freeSlots.addFirst(index);
        }

        private @NotNull SlotList requireFreeSlots() {
            SlotList links = this.freeSlots;

            Assertions.assertNotNull(links);

            return links;
        }
    }

    @Test
    void allocate_should_follow_the_reuse_recent_policy() {
        EntityPool<Unit> pool = createPool(4, StandardSlotPolicy.REUSE_RECENT);
        Unit first = pool.allocate();
        Unit second = pool.allocate();
        Unit third = pool.allocate();

        Assertions.assertNotNull(first);
        Assertions.assertNotNull(second);
        Assertions.assertNotNull(third);
        Assertions.assertEquals(List.of(1, 2, 3), List.of(first.getIndex(), second.getIndex(), third.getIndex()));

        pool.free(second);
        pool.free(first);

        Assertions.assertEquals(List.of(3), readUsed(pool));
        Assertions.assertEquals(List.of(1, 2, 4), readIndices(pool, 3));
        Assertions.assertEquals(List.of(3, 1, 2, 4), readUsed(pool));
        Assertions.assertNull(pool.allocate());
    }

    @Test
    void allocate_should_follow_the_reuse_oldest_policy() {
        EntityPool<Unit> pool = createPool(4, StandardSlotPolicy.REUSE_OLDEST);
        List<Integer> allocated = readIndices(pool, 3);

        Assertions.assertEquals(List.of(1, 2, 3), allocated);

        pool.free(pool.get(2));
        pool.free(pool.get(1));

        Assertions.assertEquals(List.of(4, 2, 1), readIndices(pool, 3));
        Assertions.assertEquals(4, pool.getAllocatedCount());
    }

    @Test
    void free_should_advance_the_generation_and_invalidate_references() {
        EntityPool<Unit> pool = createPool(2, StandardSlotPolicy.REUSE_RECENT);
        Unit unit = pool.allocate();

        Assertions.assertNotNull(unit);

        EntityRef<Unit> reference = pool.createRef(unit);
        long encoded = pool.encodeRef(unit);

        Assertions.assertSame(unit, pool.resolve(reference));
        Assertions.assertSame(unit, pool.resolveEncoded(encoded));
        Assertions.assertEquals(reference, EntityRef.decode(encoded));
        Assertions.assertEquals(encoded, reference.encode());

        pool.free(unit);

        Assertions.assertEquals(1, pool.getGeneration(unit.getIndex()));
        Assertions.assertNull(pool.resolve(reference));
        Assertions.assertNull(pool.resolveEncoded(encoded));
        Assertions.assertThrows(IllegalStateException.class, () -> pool.free(unit));
        Assertions.assertSame(unit, pool.allocate());
        Assertions.assertNull(pool.resolve(reference));
        Assertions.assertSame(unit, pool.resolve(pool.createRef(unit)));
        Assertions.assertNull(pool.resolveEncoded(EntityRef.NONE));
        Assertions.assertNull(EntityRef.decode(EntityRef.NONE));
        Assertions.assertThrows(IllegalArgumentException.class, () -> pool.free(new Unit(1)));
    }

    @Test
    void allocate_should_reset_only_the_reset_columns() {
        EntityPool<Unit> pool = createPool(1, StandardSlotPolicy.REUSE_RECENT);
        IntColumn energy = pool.getColumn(RESET_COLUMN);
        IntColumn history = pool.getColumn(KEPT_COLUMN);
        Unit unit = pool.allocate();

        Assertions.assertNotNull(unit);
        Assertions.assertEquals(50, energy.get(unit.getIndex()));
        Assertions.assertEquals(-1, history.get(unit.getIndex()));

        energy.set(unit.getIndex(), 7);
        history.set(unit.getIndex(), 9);
        unit.setPosition(30, 40);

        pool.free(unit);

        Assertions.assertSame(unit, pool.allocate());
        Assertions.assertEquals(50, energy.get(unit.getIndex()));
        Assertions.assertEquals(9, history.get(unit.getIndex()));
        Assertions.assertEquals(30, unit.getPositionX());
        Assertions.assertEquals(40, unit.getPositionY());
    }

    @Test
    void state_hash_should_depend_on_slots_entities_and_columns() {
        EntityPool<Unit> first = createPool(3, StandardSlotPolicy.REUSE_RECENT);
        EntityPool<Unit> second = createPool(3, StandardSlotPolicy.REUSE_RECENT);

        Assertions.assertEquals(computeHash(first), computeHash(second));

        Unit unit = first.allocate();

        Assertions.assertNotNull(unit);
        Assertions.assertNotEquals(computeHash(first), computeHash(second));

        Unit other = second.allocate();

        Assertions.assertNotNull(other);
        Assertions.assertEquals(computeHash(first), computeHash(second));

        first.getColumn(KEPT_COLUMN).set(unit.getIndex(), 3);

        Assertions.assertNotEquals(computeHash(first), computeHash(second));
    }

    @Test
    void commit_should_follow_the_policy_and_its_generation_rule() {
        EntityPool<Unit> pool = createPool(3, InitializeTimedPolicy.INSTANCE);
        Unit first = pool.findFirstFree();

        Assertions.assertNotNull(first);
        Assertions.assertEquals(3, first.getIndex());
        Assertions.assertThrows(IllegalStateException.class, () -> pool.advanceGeneration(pool.get(1)));
        Assertions.assertThrows(IllegalStateException.class, () -> pool.commit(pool.get(1)));

        pool.advanceGeneration(first);

        Assertions.assertEquals(2, pool.getGeneration(first.getIndex()));
        Assertions.assertFalse(pool.isAllocated(first.getIndex()));
        Assertions.assertSame(first, pool.findFirstFree());

        pool.commit(first);

        Assertions.assertTrue(pool.isAllocated(first.getIndex()));
        Assertions.assertNull(pool.findNextFree(first));
        Assertions.assertThrows(IllegalStateException.class, () -> pool.commit(first));

        pool.free(first);

        Assertions.assertEquals(2, pool.getGeneration(first.getIndex()));
        Assertions.assertSame(first, pool.allocate());
        Assertions.assertEquals(4, pool.getGeneration(first.getIndex()));
        Assertions.assertEquals(List.of(2, 1), readIndices(pool, 2));
        Assertions.assertNull(pool.findFirstFree());
        Assertions.assertNull(pool.allocate());
    }

    @Test
    void advance_generation_should_require_the_initialize_timing() {
        EntityPool<Unit> pool = createPool(1, StandardSlotPolicy.REUSE_RECENT);
        Unit unit = pool.findFirstFree();

        Assertions.assertNotNull(unit);
        Assertions.assertThrows(IllegalStateException.class, () -> pool.advanceGeneration(unit));
        Assertions.assertThrows(IndexOutOfBoundsException.class, () -> pool.get(0));
        Assertions.assertThrows(IndexOutOfBoundsException.class, () -> pool.get(2));
    }

    @Test
    void clear_should_free_every_slot_for_a_restore() {
        EntityPool<Unit> pool = createPool(3, StandardSlotPolicy.REUSE_RECENT);

        readIndices(pool, 2);
        pool.free(pool.get(1));
        pool.clear();

        Assertions.assertEquals(0, pool.getAllocatedCount());
        Assertions.assertEquals(0, pool.getGeneration(1));
        Assertions.assertNull(pool.findFirstFree());
        Assertions.assertNull(pool.findFirstUsed());

        pool.restoreAllocated(3);
        pool.restoreAllocated(1);
        pool.restoreFree(2);

        Assertions.assertThrows(IllegalStateException.class, () -> pool.restoreAllocated(3));
        Assertions.assertEquals(List.of(3, 1), readUsed(pool));
        Assertions.assertEquals(List.of(2), readIndices(pool, 1));
    }

    @Test
    void allocate_should_grow_a_growable_pool_by_its_step_up_to_its_largest_capacity() {
        EntityPool<Unit> pool = new EntityPool<>(2, 1, false,
                                                 Unit::new, StandardSlotPolicy.REUSE_RECENT, PoolGrowth.ofStep(2, 5),
                                                 List.of(RESET_COLUMN, KEPT_COLUMN));

        Assertions.assertEquals(List.of(1, 2, 3), readIndices(pool, 3));
        Assertions.assertEquals(4, pool.getCapacity());
        Assertions.assertSame(pool.get(4), pool.findFirstFree());
        Assertions.assertEquals(-1, pool.getColumn(KEPT_COLUMN).get(4));
        Assertions.assertEquals(List.of(4, 5), readIndices(pool, 2));
        Assertions.assertEquals(5, pool.getCapacity());
        Assertions.assertNull(pool.allocate());
        Assertions.assertFalse(pool.grow());
        Assertions.assertEquals(List.of(1, 2, 3, 4, 5), readUsed(pool));
    }

    @Test
    void grow_should_take_a_requested_capacity_only_when_the_growth_accepts_requests() {
        PoolGrowth unchanged = capacity -> capacity;
        EntityPool<Unit> fixed = createPool(PoolGrowth.FIXED);
        EntityPool<Unit> onRequest = createPool(PoolGrowth.ON_REQUEST);
        EntityPool<Unit> custom = createPool(unchanged);

        Assertions.assertFalse(PoolGrowth.FIXED.acceptsRequests());
        Assertions.assertTrue(PoolGrowth.ON_REQUEST.acceptsRequests());
        Assertions.assertTrue(unchanged.acceptsRequests());
        Assertions.assertThrows(IllegalStateException.class, () -> fixed.grow(4));
        Assertions.assertEquals(2, fixed.getCapacity());

        onRequest.grow(4);
        custom.grow(4);

        Assertions.assertEquals(4, onRequest.getCapacity());
        Assertions.assertEquals(4, custom.getCapacity());
        Assertions.assertFalse(onRequest.grow(), "a pool that grows on request does not grow by itself");
    }

    @Test
    void grow_should_keep_the_capacity_when_the_growth_accepts_no_requests() {
        PoolGrowth closed = new PoolGrowth() {
            @Override
            public int getGrownCapacity(int capacity) {
                return capacity + 2;
            }

            @Override
            public boolean acceptsRequests() {
                return false;
            }
        };
        EntityPool<Unit> pool = createPool(closed);

        Assertions.assertFalse(pool.grow());
        Assertions.assertEquals(2, pool.getCapacity());
    }

    @Test
    void a_zero_based_pool_names_its_first_entity_zero() {
        EntityPool<Unit> pool = new EntityPool<>(2, 0, false,
                                                 Unit::new, StandardSlotPolicy.REUSE_RECENT, PoolGrowth.FIXED,
                                                 List.of(RESET_COLUMN, KEPT_COLUMN));
        Unit first = pool.allocate();

        Assertions.assertNotNull(first);
        Assertions.assertEquals(0, first.getIndex());
        Assertions.assertSame(first, pool.get(0));
        Assertions.assertTrue(pool.isAllocated(0));
        Assertions.assertEquals(50, pool.getColumn(RESET_COLUMN).get(0));

        EntityRef<Unit> reference = pool.createRef(first);

        Assertions.assertNotEquals(EntityRef.NONE, pool.encodeRef(first));
        Assertions.assertSame(first, pool.resolve(reference));

        pool.free(first);

        Assertions.assertNull(pool.resolve(reference));
        Assertions.assertEquals(List.of(0, 1), readIndices(pool, 2));
        Assertions.assertThrows(IndexOutOfBoundsException.class, () -> pool.get(2));
        Assertions.assertFalse(pool.contains(new Unit(0)));
    }

    @Test
    void the_free_list_links_of_allocated_and_retired_slots_belong_to_the_policy() {
        ActiveListPolicy policy = new ActiveListPolicy();
        EntityPool<Unit> pool = new EntityPool<>(4, 1, false, Unit::new, policy, PoolGrowth.ON_REQUEST, List.of(RESET_COLUMN, KEPT_COLUMN));
        SlotList freeSlots = policy.requireFreeSlots();

        Assertions.assertSame(pool.getColumns(), policy.columns, "a pool outside a game hands its declared columns to the policy");
        Assertions.assertEquals(List.of(1, 2, 3), readIndices(pool, 3));
        Assertions.assertEquals(List.of(3, 2, 1), policy.readActive(), "the commit leaves the links of the allocated slot to the policy");

        pool.free(pool.get(2));
        pool.retire(pool.get(3));

        Assertions.assertEquals(List.of(3, 1), policy.readActive(), "the retire leaves the links of the retired slot to the policy");
        Assertions.assertEquals(List.of(4, 2), readFree(pool));

        pool.release(pool.get(3));

        Assertions.assertEquals(List.of(1), policy.readActive());
        Assertions.assertEquals(List.of(4, 3, 2), readFree(pool));

        pool.grow(6);

        Assertions.assertEquals(List.of(5, 6), readFree(pool), "a growth that replaces the free list leaves the earlier free slots unlinked");
        Assertions.assertEquals(List.of(5, 6), readIndices(pool, 2));
        Assertions.assertNull(pool.allocate(), "a free slot the policy does not link is not allocated");
        Assertions.assertFalse(pool.isAllocated(4));
        Assertions.assertEquals(List.of(6, 5, 1), policy.readActive());

        long hash = computeHash(pool);

        freeSlots.setNext(1, 4);

        Assertions.assertNotEquals(hash, computeHash(pool), "the state hash takes the links of an allocated slot as they are");

        freeSlots.setNext(1, SlotList.NONE);

        Assertions.assertEquals(hash, computeHash(pool));

        pool.clear();

        Assertions.assertEquals(SlotList.NONE, freeSlots.getNext(6), "a clear unlinks the allocated slots too");
    }

    @Test
    void allocate_should_refuse_an_allocated_first_free_slot_by_default() {
        WrittenFreeListPolicy policy = new WrittenFreeListPolicy(GenerationTiming.ON_FREE, AllocatedSlotRule.REFUSE);
        EntityPool<Unit> pool = createPool(2, policy);
        Unit unit = pool.allocate();

        Assertions.assertNotNull(unit);

        policy.requireFreeSlots().addFirst(unit.getIndex());

        Assertions.assertSame(unit, pool.findFirstFree());
        Assertions.assertThrows(IllegalStateException.class, pool::allocate);
        Assertions.assertThrows(IllegalStateException.class, () -> pool.commit(unit));
        Assertions.assertEquals(1, pool.getAllocatedCount());
        Assertions.assertEquals(0, pool.getGeneration(unit.getIndex()));
        Assertions.assertEquals(AllocatedSlotRule.REFUSE, StandardSlotPolicy.REUSE_RECENT.getAllocatedSlotRule());
    }

    @Test
    void allocate_should_hand_an_allocated_first_free_slot_out_again_in_its_place_when_the_policy_reuses_it() {
        WrittenFreeListPolicy policy = new WrittenFreeListPolicy(GenerationTiming.ON_FREE, AllocatedSlotRule.REUSE);
        EntityPool<Unit> pool = createPool(3, policy);
        IntColumn energy = pool.getColumn(RESET_COLUMN);
        IntColumn history = pool.getColumn(KEPT_COLUMN);
        Unit first = pool.allocate();

        Assertions.assertNotNull(first);
        Assertions.assertNotNull(pool.allocate());

        EntityRef<Unit> reference = pool.createRef(first);

        energy.set(first.getIndex(), 7);
        history.set(first.getIndex(), 9);

        policy.requireFreeSlots().addFirst(first.getIndex());

        Assertions.assertSame(first, pool.allocate());
        Assertions.assertEquals(2, pool.getAllocatedCount());
        Assertions.assertEquals(List.of(1, 2), readUsed(pool), "the slot stays in its place among the used slots");
        Assertions.assertEquals(List.of(3), readFree(pool));
        Assertions.assertEquals(1, pool.getGeneration(first.getIndex()), "the commit advances the generation, since the slot was not freed");
        Assertions.assertNull(pool.resolve(reference));
        Assertions.assertEquals(50, energy.get(first.getIndex()));
        Assertions.assertEquals(9, history.get(first.getIndex()));
    }

    @Test
    void a_reused_slot_advances_its_generation_once_with_the_initialize_timing() {
        WrittenFreeListPolicy policy = new WrittenFreeListPolicy(GenerationTiming.ON_INITIALIZE, AllocatedSlotRule.REUSE);
        EntityPool<Unit> pool = createPool(2, policy);
        Unit unit = pool.allocate();

        Assertions.assertNotNull(unit);
        Assertions.assertEquals(1, pool.getGeneration(unit.getIndex()));

        policy.requireFreeSlots().addFirst(unit.getIndex());
        pool.advanceGeneration(unit);
        pool.commit(unit);

        Assertions.assertEquals(2, pool.getGeneration(unit.getIndex()));
        Assertions.assertTrue(pool.isAllocated(unit.getIndex()));
        Assertions.assertEquals(List.of(1), readUsed(pool));
        Assertions.assertEquals(List.of(2), readFree(pool));
    }

    @Test
    void allocate_should_refuse_a_retired_first_free_slot() {
        for (AllocatedSlotRule rule : AllocatedSlotRule.values()) {
            WrittenFreeListPolicy policy = new WrittenFreeListPolicy(GenerationTiming.ON_FREE, rule);
            EntityPool<Unit> pool = createPool(2, policy);
            Unit unit = pool.allocate();

            Assertions.assertNotNull(unit);

            pool.retire(unit);
            policy.requireFreeSlots().addFirst(unit.getIndex());

            Assertions.assertSame(unit, pool.findFirstFree());
            Assertions.assertThrows(IllegalStateException.class, pool::allocate, rule.name());
            Assertions.assertThrows(IllegalStateException.class, () -> pool.commit(unit), rule.name());
            Assertions.assertTrue(pool.isRetired(unit.getIndex()));
            Assertions.assertFalse(pool.isAllocated(unit.getIndex()));
            Assertions.assertEquals(List.of(), readUsed(pool));
        }
    }

    @Test
    void acquire_scratch_should_hand_out_a_slot_the_pool_never_allocates_lists_references_or_counts() {
        EntityPool<ColumnMarker> pool = createScratchPool(2, StandardSlotPolicy.REUSE_RECENT);
        ColumnMarker scratch = pool.acquireScratch();

        Assertions.assertTrue(pool.hasScratchSlot());
        Assertions.assertTrue(pool.isScratchHeld());
        Assertions.assertEquals(0, scratch.getIndex());
        Assertions.assertFalse(pool.contains(scratch));
        Assertions.assertEquals(2, pool.getCapacity());
        Assertions.assertEquals(0, pool.getAllocatedCount());
        Assertions.assertThrows(IllegalStateException.class, pool::acquireScratch, "the scratch slot is held once at a time");
        Assertions.assertThrows(IllegalArgumentException.class, () -> pool.createRef(scratch));
        Assertions.assertThrows(IllegalArgumentException.class, () -> pool.encodeRef(scratch));
        Assertions.assertThrows(IllegalArgumentException.class, () -> pool.commit(scratch));
        Assertions.assertThrows(IllegalArgumentException.class, () -> pool.free(scratch));
        Assertions.assertThrows(IllegalArgumentException.class, () -> pool.retire(scratch));
        Assertions.assertEquals(List.of(1, 2), readIndices(pool, 2));
        Assertions.assertNull(pool.allocate());
        Assertions.assertEquals(List.of(1, 2), readUsed(pool));
        Assertions.assertEquals(2, pool.getAllocatedCount());

        pool.releaseScratch(scratch);

        Assertions.assertFalse(pool.isScratchHeld());
        Assertions.assertSame(scratch, pool.acquireScratch(), "the scratch entity is the same object for the pool's lifetime");
    }

    @Test
    void release_scratch_should_reset_every_column_entry_of_the_scratch_slot() {
        EntityPool<ColumnMarker> pool = createScratchPool(1, StandardSlotPolicy.REUSE_RECENT);
        IntColumn energy = pool.getColumn(RESET_COLUMN);
        IntColumn history = pool.getColumn(KEPT_COLUMN);
        IntColumn mark = pool.getColumn(LOCAL_COLUMN);
        ColumnMarker slot = pool.allocate();
        ColumnMarker scratch = pool.acquireScratch();

        Assertions.assertNotNull(slot);
        Assertions.assertEquals(50, energy.get(scratch.getIndex()));
        Assertions.assertEquals(-1, history.get(scratch.getIndex()));

        energy.set(scratch.getIndex(), WRITTEN_ENERGY);
        history.set(scratch.getIndex(), WRITTEN_HISTORY);
        mark.set(scratch.getIndex(), WRITTEN_MARK);
        history.set(slot.getIndex(), WRITTEN_HISTORY);

        pool.releaseScratch(scratch);

        Assertions.assertEquals(50, energy.get(scratch.getIndex()));
        Assertions.assertEquals(-1, history.get(scratch.getIndex()), "a kept column is reset too");
        Assertions.assertEquals(0, mark.get(scratch.getIndex()), "a local column is reset too");
        Assertions.assertEquals(WRITTEN_HISTORY, history.get(slot.getIndex()), "the slots keep their values");
        Assertions.assertThrows(IllegalStateException.class, () -> pool.releaseScratch(scratch));
        Assertions.assertThrows(IllegalArgumentException.class, () -> pool.releaseScratch(slot));
    }

    @Test
    void the_scratch_slot_leaves_the_state_hash_and_the_slot_order_as_they_are() {
        EntityPool<ColumnMarker> used = createScratchPool(3, InitializeTimedPolicy.INSTANCE);
        EntityPool<ColumnMarker> unused = createScratchPool(3, InitializeTimedPolicy.INSTANCE);
        EntityPool<ColumnMarker> plain = new EntityPool<>(3, ColumnMarker::new, InitializeTimedPolicy.INSTANCE, MARKER_COLUMNS);
        ColumnMarker scratch = used.acquireScratch();

        used.getColumn(RESET_COLUMN).set(scratch.getIndex(), WRITTEN_ENERGY);
        used.getColumn(KEPT_COLUMN).set(scratch.getIndex(), WRITTEN_HISTORY);

        Assertions.assertEquals(computeHash(unused), computeHash(used), "the state hash leaves the held scratch slot out");
        Assertions.assertEquals(computeHash(plain), computeHash(used), "a pool with a scratch slot hashes as one without");
        Assertions.assertEquals(readFree(plain), readFree(used));
        Assertions.assertEquals(readIndices(plain, 2), readIndices(used, 2), "the scratch slot leaves the slot order as the policy steers it");

        used.releaseScratch(scratch);
        readIndices(unused, 2);

        Assertions.assertEquals(computeHash(unused), computeHash(used));
        Assertions.assertEquals(readFree(unused), readFree(used));
    }

    @Test
    void clear_should_release_the_scratch_slot_with_every_column_entry_at_its_default() {
        EntityPool<ColumnMarker> pool = createScratchPool(2, StandardSlotPolicy.REUSE_RECENT);
        ColumnMarker scratch = pool.acquireScratch();

        pool.getColumn(KEPT_COLUMN).set(scratch.getIndex(), WRITTEN_HISTORY);

        pool.clear();

        Assertions.assertFalse(pool.isScratchHeld());
        Assertions.assertEquals(-1, pool.getColumn(KEPT_COLUMN).get(scratch.getIndex()));
        Assertions.assertSame(scratch, pool.acquireScratch());
    }

    @Test
    void the_factory_creates_the_scratch_entity_first_and_a_growth_leaves_it_in_place() {
        List<Integer> created = new ArrayList<>();
        EntityFactory<ColumnMarker> factory = index -> {
            created.add(index);

            return new ColumnMarker(index);
        };
        EntityPool<ColumnMarker> pool = new EntityPool<>(2, 1, true,
                                                         factory, StandardSlotPolicy.REUSE_RECENT, PoolGrowth.ofStep(2, 4),
                                                         MARKER_COLUMNS);
        ColumnMarker scratch = pool.acquireScratch();

        Assertions.assertEquals(List.of(0, 1, 2), created);

        pool.getColumn(KEPT_COLUMN).set(scratch.getIndex(), WRITTEN_HISTORY);

        Assertions.assertEquals(List.of(1, 2, 3), readIndices(pool, 3));
        Assertions.assertEquals(4, pool.getCapacity());
        Assertions.assertEquals(List.of(0, 1, 2, 3, 4), created);
        Assertions.assertEquals(WRITTEN_HISTORY, pool.getColumn(KEPT_COLUMN).get(scratch.getIndex()), "a growth keeps the held scratch slot");
        Assertions.assertEquals(-1, pool.getColumn(KEPT_COLUMN).get(4), "the added slots get the column defaults");
    }

    @Test
    void acquire_scratch_should_need_a_one_based_pool_with_a_scratch_slot() {
        EntityPool<ColumnMarker> plain = new EntityPool<>(1, ColumnMarker::new, StandardSlotPolicy.REUSE_RECENT, MARKER_COLUMNS);

        Assertions.assertFalse(plain.hasScratchSlot());
        Assertions.assertThrows(IllegalStateException.class, plain::acquireScratch);
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> new EntityPool<>(1, 0, true,
                                                       ColumnMarker::new, StandardSlotPolicy.REUSE_RECENT, PoolGrowth.FIXED,
                                                       MARKER_COLUMNS));
    }

    @Test
    void has_machine_state_should_answer_for_the_machine_columns() {
        ColumnKey<IntColumn> machineColumn = ColumnKey.ofInt("tally", 0, ColumnReset.KEEP).withScope(StateScope.MACHINE);
        EntityPool<ColumnMarker> shared = new EntityPool<>(2, ColumnMarker::new, StandardSlotPolicy.REUSE_RECENT, MARKER_COLUMNS);
        EntityPool<ColumnMarker> machine = new EntityPool<>(2, ColumnMarker::new, StandardSlotPolicy.REUSE_RECENT,
                                                            List.of(RESET_COLUMN, machineColumn));

        Assertions.assertFalse(shared.hasMachineState(), "local columns are not machine state");
        Assertions.assertTrue(machine.hasMachineState());
    }

    @Test
    void constructor_should_reject_an_invalid_capacity() {
        Assertions.assertThrows(IllegalArgumentException.class, () -> createPool(-1, StandardSlotPolicy.REUSE_RECENT));
        Assertions.assertThrows(IllegalArgumentException.class, () -> createPool(EntityPool.MAXIMUM_CAPACITY + 1, StandardSlotPolicy.REUSE_RECENT));
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> new EntityPool<>(2, index -> new Unit(1), StandardSlotPolicy.REUSE_RECENT, List.of()));
    }

    private static @NotNull EntityPool<Unit> createPool(int capacity, @NotNull SlotPolicy policy) {
        return new EntityPool<>(capacity, Unit::new, policy, List.of(RESET_COLUMN, KEPT_COLUMN));
    }

    private static @NotNull EntityPool<Unit> createPool(@NotNull PoolGrowth growth) {
        return new EntityPool<>(2, 1, false, Unit::new, StandardSlotPolicy.REUSE_RECENT, growth, List.of(RESET_COLUMN, KEPT_COLUMN));
    }

    private static @NotNull EntityPool<ColumnMarker> createScratchPool(int capacity, @NotNull SlotPolicy policy) {
        return new EntityPool<>(capacity, 1, true, ColumnMarker::new, policy, PoolGrowth.FIXED, MARKER_COLUMNS);
    }

    private static <E extends Entity> @NotNull List<Integer> readIndices(@NotNull EntityPool<E> pool, int count) {
        List<Integer> indices = new ArrayList<>();

        for (int allocation = 0; allocation < count; allocation++) {
            E entity = pool.allocate();

            Assertions.assertNotNull(entity);

            indices.add(entity.getIndex());
        }

        return indices;
    }

    private static <E extends Entity> @NotNull List<Integer> readFree(@NotNull EntityPool<E> pool) {
        List<Integer> indices = new ArrayList<>();

        for (E entity = pool.findFirstFree(); entity != null; entity = pool.findNextFree(entity)) {
            indices.add(entity.getIndex());
        }

        return indices;
    }

    private static <E extends Entity> @NotNull List<Integer> readUsed(@NotNull EntityPool<E> pool) {
        List<Integer> indices = new ArrayList<>();

        for (E entity = pool.findFirstUsed(); entity != null; entity = pool.findNextUsed(entity)) {
            indices.add(entity.getIndex());
        }

        return indices;
    }

    private static <E extends Entity> long computeHash(@NotNull EntityPool<E> pool) {
        StateHash hash = new StateHash();

        pool.contributeStateHash(hash, StateScope.MACHINE);

        return hash.getValue();
    }
}
