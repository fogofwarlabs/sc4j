package org.fogofwarlabs.sc4j.engine.entity.pool;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.column.Column;
import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.column.ColumnTable;
import org.fogofwarlabs.sc4j.engine.entity.Entity;
import org.fogofwarlabs.sc4j.engine.entity.EntityFactory;
import org.fogofwarlabs.sc4j.engine.entity.EntityRef;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameDefinition;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;

/**
 * Holds the entity slots of one kind with their generations and columns: the read view that every system has
 * ({@link Game#getPool}). Only the owner of the kind changes the allocation, through its
 * {@link EntityAllocator}.
 * <p>
 * The slot entities have the indices from the index base up ({@link #getIndexBase()}): {@code 1} up to the capacity, or {@code 0} up to the
 * capacity minus one in a zero-based pool. The capacity is fixed unless the pool grows ({@link PoolGrowth}).
 * <p>
 * Lifecycle (the operations are the allocator's):
 * <ul>
 *     <li>Creation: the factory creates every slot object in ascending index order, the columns are created in registration order with their
 *     defaults, and the policy links every slot into the free list.</li>
 *     <li>Allocation: the allocating system takes the first free slot ({@link #findFirstFree()}), initializes its entity fields and commits it
 *     ({@link EntityAllocator#commit}); with {@link GenerationTiming#ON_INITIALIZE} it advances the generation
 *     ({@link EntityAllocator#advanceGeneration}) in between. The commit lets the policy unlink the slot, marks it allocated, links it after the
 *     last used slot and resets its {@link ColumnReset#ON_ALLOCATE} columns in registration order. A failed
 *     initialization leaves the slot free. {@link EntityAllocator#allocate()} does all steps and leaves the entity fields as they are. An already
 *     allocated first free slot is handled by {@link AllocatedSlotRule}; a retired one is refused.</li>
 *     <li>{@link EntityAllocator#free}: unlinks the slot from the used slots, marks it free, advances its generation with
 *     {@link GenerationTiming#ON_FREE} and lets the policy link it into the free list. Columns and entity fields keep their values.</li>
 *     <li>{@link EntityAllocator#retire} and {@link EntityAllocator#release}: a free in two steps. The retire unlinks the slot from the used
 *     slots, marks it unallocated, advances its generation with {@link GenerationTiming#ON_FREE} and links it after the last retired slot; the
 *     release unlinks it from the retired slots and lets the policy link it into the free list. A retired slot is invisible to iteration of
 *     the used slots and to references, and keeps its fields and columns ({@link #findFirstRetired()}).</li>
 * </ul>
 * The used slots are iterated in allocation order ({@link #findFirstUsed()}, {@link #findNextUsed}). The free list and its links belong to the
 * policy ({@link SlotPolicy}, link contract); the state hash and the snapshot take every link as it is.
 * <p>
 * A reference ({@link EntityRef}) names a slot and its generation; a reference to a freed entity resolves to nothing. The index accessors
 * ({@link #get(int)}, {@link #isAllocated(int)}, the generation accessors) take the entity index. Capacity listeners
 * ({@link #addCapacityListener}) are notified in registration order after every growth and after a snapshot restore that changed the
 * capacity.
 * <p>
 * A one-based pool may have a scratch slot ({@link GameDefinition.Builder#setScratchSlot}): a stand-in entity
 * under index {@code 0} for questions about an entity that does not exist yet. The caller acquires it ({@link #acquireScratch()}), fills its
 * columns and entity fields, and releases it ({@link #releaseScratch}). It is in no slot list, iteration, reference or count, and the policy
 * never sees it. The state hash and the snapshot hold nothing of it; its column entries are at their defaults whenever it is not held, and a
 * snapshot cannot be written while it is held. Its entity fields keep what an earlier use wrote, also across a restore.
 *
 * @param <E> the entity type
 */
public final class EntityPool<E extends Entity> implements StateHashContributor {
    /**
     * The largest capacity: the slot arrays, one entry longer than the capacity, fit the largest array length ({@code Integer.MAX_VALUE - 8}),
     * and every slot index fits an encoded reference ({@link EntityRef#MAXIMUM_SLOT_INDEX}). A column with several values per slot may bound the
     * capacity further.
     */
    public static final int MAXIMUM_CAPACITY = Integer.MAX_VALUE - 9;

    /**
     * The listeners of a pool without listeners.
     */
    private static final @NotNull PoolCapacityListener @NotNull [] NO_LISTENERS = new PoolCapacityListener[0];

    /**
     * The entity index of the scratch slot, below the first slot of a one-based pool.
     */
    private static final int SCRATCH_INDEX = 0;

    private final int indexBase;
    private final @NotNull EntityFactory<? extends E> factory;
    private final @NotNull SlotPolicy policy;
    private final @NotNull PoolGrowth growth;

    private int capacity;
    private @NotNull E @NotNull [] entities;
    private boolean concurrentEntities;
    private final @NotNull ColumnTable columns;

    private final @Nullable E scratch;
    private boolean scratchHeld;

    private boolean @NotNull [] allocated;
    private boolean @NotNull [] retired;
    private int @NotNull [] generations;

    private final @NotNull SlotList freeSlots;
    private final @NotNull SlotList usedSlots;
    private final @NotNull SlotList retiredSlots;

    private @NotNull PoolCapacityListener @NotNull [] capacityListeners;

    /**
     * Creates an {@link EntityPool} instance of a fixed capacity with one-based indices, without scratch slot and with every slot free.
     *
     * @param capacity the number of slots, {@code 0} up to {@link #MAXIMUM_CAPACITY}
     * @param factory  creates the entity object of each slot
     * @param policy   decides the order of the free slots and the generation rule
     * @param columns  the column keys in declaration order
     * @throws IllegalArgumentException if the capacity is out of range, a column is listed twice or the factory creates an entity with another index
     */
    EntityPool(int capacity, @NotNull EntityFactory<? extends E> factory, @NotNull SlotPolicy policy, @NotNull List<@NotNull ColumnKey<?>> columns) {
        this(capacity, 1, false, factory, policy, PoolGrowth.FIXED, columns);
    }

    /**
     * Creates an {@link EntityPool} instance with every slot free. The factory creates the scratch entity first, if any, then the slot entities in
     * ascending index order.
     *
     * @param capacity    the number of slots, {@code 0} up to {@link #MAXIMUM_CAPACITY}
     * @param indexBase   the index of the first slot's entity, {@code 0} or {@code 1}
     * @param scratchSlot {@code true} for a pool with a scratch slot ({@link #acquireScratch()}), which is one-based
     * @param factory     creates the entity object of each slot and of the scratch slot
     * @param policy      decides the order of the free slots and the generation rule
     * @param growth      decides how the pool grows, {@link PoolGrowth#FIXED} for a pool that never grows
     * @param columns     the column keys in declaration order
     * @throws IllegalArgumentException if the capacity, the index base, the scratch slot or the columns are invalid, or an entity gets another index
     */
    @SuppressWarnings("unchecked")
    EntityPool(int capacity, int indexBase, boolean scratchSlot,
               @NotNull EntityFactory<? extends E> factory, @NotNull SlotPolicy policy, @NotNull PoolGrowth growth,
               @NotNull List<@NotNull ColumnKey<?>> columns) {
        if (capacity < 0 || capacity > MAXIMUM_CAPACITY) {
            throw Exceptions.newIllegalArgumentException("The pool capacity must be 0..{0}: {1}", MAXIMUM_CAPACITY, capacity);
        }

        if (indexBase != 0 && indexBase != 1) {
            throw Exceptions.newIllegalArgumentException("The index base of a pool must be 0 or 1: {0}", indexBase);
        }

        if (scratchSlot && indexBase != 1) {
            throw Exceptions.newIllegalArgumentException("A pool with a scratch slot is one-based, not of index base {0}.", indexBase);
        }

        this.indexBase = indexBase;
        this.factory   = factory;
        this.policy    = policy;
        this.growth    = growth;

        this.capacity = capacity;
        // The array holds only objects of the factory, all of type E.
        this.entities           = (E[]) new Entity[capacity];
        this.concurrentEntities = true;
        this.columns            = new ColumnTable(columns, capacity + indexBase);

        this.scratch     = scratchSlot ? this.createEntity(SCRATCH_INDEX) : null;
        this.scratchHeld = false;

        this.allocated   = new boolean[capacity + 1];
        this.retired     = new boolean[capacity + 1];
        this.generations = new int[capacity + 1];

        this.freeSlots    = new SlotList(capacity);
        this.usedSlots    = new SlotList(capacity);
        this.retiredSlots = new SlotList(capacity);

        this.capacityListeners = NO_LISTENERS;

        this.createEntities(1, capacity);

        policy.onColumnsCreated(this.columns);
        policy.initialize(this.freeSlots, capacity);
    }

    /**
     * @return the number of slots, changed by a growth ({@link PoolGrowth}) or a snapshot restore
     */
    public int getCapacity() {
        return this.capacity;
    }

    /**
     * @return the index of the first slot's entity, {@code 1} by default or {@code 0} for a zero-based pool
     */
    public int getIndexBase() {
        return this.indexBase;
    }

    /**
     * @return how the pool grows, {@link PoolGrowth#FIXED} for a pool that never grows
     */
    public @NotNull PoolGrowth getGrowth() {
        return this.growth;
    }

    /**
     * @return {@code true} if the pool has a scratch slot ({@link #acquireScratch()}), {@code false} otherwise
     */
    public boolean hasScratchSlot() {
        return this.scratch != null;
    }

    /**
     * @return {@code true} if the scratch slot is acquired ({@link #acquireScratch()}) and not released, {@code false} otherwise
     */
    public boolean isScratchHeld() {
        return this.scratchHeld;
    }

    /**
     * @return the number of allocated slots
     */
    public int getAllocatedCount() {
        return this.usedSlots.getSize();
    }

    /**
     * @return the policy that decides the order of the free slots and the generation rule
     */
    public @NotNull SlotPolicy getPolicy() {
        return this.policy;
    }

    /**
     * Returns the entity object of a slot, allocated or not.
     *
     * @param index the entity index, the index base up to the base plus the capacity minus one
     * @return the entity object
     * @throws IndexOutOfBoundsException if the index names no slot
     */
    public @NotNull E get(int index) {
        return this.entities[index - this.indexBase];
    }

    /**
     * Checks whether an entity is the entity of a slot of this pool.
     *
     * @param entity the entity
     * @return {@code true} if the entity is this pool's entity of its index, {@code false} otherwise, also for the scratch entity
     */
    public boolean contains(@NotNull Entity entity) {
        int slot = this.toSlot(entity.getIndex());

        return slot >= 1 && slot <= this.capacity && this.entities[slot - 1] == entity;
    }

    /**
     * Checks whether a slot is allocated.
     *
     * @param index the entity index, the index base up to the base plus the capacity minus one
     * @return {@code true} if the slot is allocated, {@code false} otherwise
     */
    public boolean isAllocated(int index) {
        return this.allocated[this.toSlot(index)];
    }

    /**
     * Checks whether a slot is retired ({@link EntityAllocator#retire}).
     *
     * @param index the entity index, the index base up to the base plus the capacity minus one
     * @return {@code true} if the slot is retired, {@code false} otherwise
     */
    public boolean isRetired(int index) {
        return this.retired[this.toSlot(index)];
    }

    /**
     * Returns the generation of a slot: {@code 0} for a new slot, then advanced by the policy's generation rule.
     *
     * @param index the entity index, the index base up to the base plus the capacity minus one
     * @return the generation
     */
    public int getGeneration(int index) {
        return this.generations[this.toSlot(index)];
    }

    /**
     * Sets the generation of a slot, for a restore.
     *
     * @param index      the entity index, the index base up to the base plus the capacity minus one
     * @param generation the generation
     */
    void setGeneration(int index, int generation) {
        this.generations[this.toSlot(index)] = generation;
    }

    /**
     * Returns the first free slot, the one the next allocation takes, without allocating it.
     *
     * @return the entity of the first free slot, or {@code null} if the free list is empty
     */
    public @Nullable E findFirstFree() {
        int index = this.freeSlots.getFirst();

        return index == SlotList.NONE ? null : this.entities[index - 1];
    }

    /**
     * Returns the free slot after a free slot, in the order the next allocations take them.
     *
     * @param entity the entity of a free slot of this pool
     * @return the entity of the next free slot, or {@code null} after the last one
     */
    public @Nullable E findNextFree(@NotNull E entity) {
        int index = this.freeSlots.getNext(this.toSlot(entity.getIndex()));

        return index == SlotList.NONE ? null : this.entities[index - 1];
    }

    /**
     * Returns the first allocated slot, where an iteration of the used slots in allocation order starts. Allocates nothing.
     *
     * @return the entity of the first allocated slot, or {@code null} if no slot is allocated
     */
    public @Nullable E findFirstUsed() {
        int index = this.usedSlots.getFirst();

        return index == SlotList.NONE ? null : this.entities[index - 1];
    }

    /**
     * Returns the allocated slot after an allocated slot, in allocation order. A freed slot has no next slot; an iteration that may free the
     * current entity reads the next one first. Allocates nothing.
     *
     * @param entity the entity of an allocated slot of this pool
     * @return the entity of the next allocated slot, or {@code null} after the last one
     */
    public @Nullable E findNextUsed(@NotNull E entity) {
        int index = this.usedSlots.getNext(this.toSlot(entity.getIndex()));

        return index == SlotList.NONE ? null : this.entities[index - 1];
    }

    /**
     * Returns the first retired slot, where an iteration of the retired slots in retire order starts. Allocates nothing.
     *
     * @return the entity of the first retired slot, or {@code null} if no slot is retired
     */
    public @Nullable E findFirstRetired() {
        int index = this.retiredSlots.getFirst();

        return index == SlotList.NONE ? null : this.entities[index - 1];
    }

    /**
     * Returns the retired slot after a retired slot, in retire order. A released slot has no next slot; an iteration that may release the
     * current entity reads the next one first. Allocates nothing.
     *
     * @param entity the entity of a retired slot of this pool
     * @return the entity of the next retired slot, or {@code null} after the last one
     */
    public @Nullable E findNextRetired(@NotNull E entity) {
        int index = this.retiredSlots.getNext(this.toSlot(entity.getIndex()));

        return index == SlotList.NONE ? null : this.entities[index - 1];
    }

    /**
     * @return the columns of this pool
     */
    public @NotNull ColumnTable getColumns() {
        return this.columns;
    }

    /**
     * Returns a column of this pool.
     *
     * @param <C> the column type
     * @param key the column key
     * @return the column
     * @throws IllegalArgumentException if the key is not registered for this pool
     */
    public <C extends Column> @NotNull C getColumn(@NotNull ColumnKey<C> key) {
        return this.columns.get(key);
    }

    /**
     * Registers a listener that is notified after every capacity change: a growth, or a snapshot restore that changed the capacity. Listeners are
     * notified in registration order.
     *
     * @param listener the listener
     */
    public void addCapacityListener(@NotNull PoolCapacityListener listener) {
        int count = this.capacityListeners.length;

        this.capacityListeners        = Arrays.copyOf(this.capacityListeners, count + 1);
        this.capacityListeners[count] = listener;
    }

    /**
     * Removes a capacity listener registered with {@link #addCapacityListener}.
     *
     * @param listener the listener
     * @return {@code true} if the listener was registered, {@code false} otherwise
     */
    public boolean removeCapacityListener(@NotNull PoolCapacityListener listener) {
        int count = this.capacityListeners.length;

        for (int index = 0; index < count; index++) {
            if (this.capacityListeners[index] == listener) {
                PoolCapacityListener[] listeners = new PoolCapacityListener[count - 1];

                System.arraycopy(this.capacityListeners, 0, listeners, 0, index);
                System.arraycopy(this.capacityListeners, index + 1, listeners, index, count - index - 1);
                this.capacityListeners = listeners;

                return true;
            }
        }

        return false;
    }


    /**
     * Acquires the entity of the scratch slot; the caller releases it with {@link #releaseScratch}. Every column entry of the entity is at its
     * default. Its entity fields keep what an earlier use wrote, also across a restore; the caller writes every entity field it reads.
     *
     * @return the scratch entity, the same object for the pool's lifetime
     * @throws IllegalStateException if the pool has no scratch slot or the scratch slot is held
     */
    public @NotNull E acquireScratch() {
        E entity = this.scratch;

        if (entity == null) {
            throw Exceptions.newIllegalStateException("The pool has no scratch slot.");
        }

        if (this.scratchHeld) {
            throw Exceptions.newIllegalStateException("The scratch slot of the pool is held.");
        }

        this.scratchHeld = true;

        return entity;
    }

    /**
     * Releases the scratch slot: every column entry of the scratch entity is reset to its default, in registration order
     * ({@link ColumnTable#resetAllColumns}).
     *
     * @param entity the scratch entity
     * @throws IllegalArgumentException if the entity is not the scratch entity of this pool
     * @throws IllegalStateException    if the scratch slot is not held
     */
    public void releaseScratch(@NotNull E entity) {
        if (entity != this.scratch) {
            throw Exceptions.newIllegalArgumentException("The entity of index {0} is not the scratch entity of this pool.", entity.getIndex());
        }

        if (!this.scratchHeld) {
            throw Exceptions.newIllegalStateException("The scratch slot of the pool is not held.");
        }

        this.resetScratch();
    }


    /**
     * Allocates the first free slot: grows the pool by its growth when no slot is free ({@link #grow()}), advances the slot's generation with
     * {@link GenerationTiming#ON_INITIALIZE}, then commits it.
     *
     * @return the allocated entity, or {@code null} if the free list is empty and the pool does not grow
     * @throws IllegalStateException if the first free slot is retired, or is allocated and the policy refuses it ({@link AllocatedSlotRule})
     */
    @Nullable E allocate() {
        E entity = this.findFirstFree();

        if (entity == null && this.grow()) {
            entity = this.findFirstFree();
        }

        if (entity == null) {
            return null;
        }

        if (this.policy.getGenerationTiming() == GenerationTiming.ON_INITIALIZE) {
            this.advanceGeneration(entity);
        }

        this.commit(entity);

        return entity;
    }

    /**
     * Advances the generation of the first free slot before its commit.
     *
     * @param entity the entity of the first free slot
     * @throws IllegalArgumentException if the entity does not belong to this pool
     * @throws IllegalStateException    if generations advance on free, or the entity is retired, not the first free slot, or allocated and refused
     */
    void advanceGeneration(@NotNull E entity) {
        if (this.policy.getGenerationTiming() != GenerationTiming.ON_INITIALIZE) {
            throw Exceptions.newIllegalStateException("The pool policy advances generations on free.");
        }

        int index = this.checkFirstFree(entity);

        this.generations[index] = this.policy.advanceGeneration(this.generations[index]);
    }

    /**
     * Commits the allocation of the initialized first free slot: the policy unlinks it from the free list, the slot is marked allocated and
     * linked after the last used slot, and its {@link ColumnReset#ON_ALLOCATE} columns are reset. An already
     * allocated slot keeps its place among the used slots ({@link AllocatedSlotRule#REUSE}).
     *
     * @param entity the entity of the first free slot
     * @throws IllegalArgumentException if the entity does not belong to this pool
     * @throws IllegalStateException    if the entity is not the first free slot, or is retired, or is allocated and the policy refuses it
     */
    void commit(@NotNull E entity) {
        int index = this.checkFirstFree(entity);
        boolean reused = this.allocated[index];

        this.policy.unlink(this.freeSlots, index);

        if (!reused) {
            this.allocated[index] = true;
            this.usedSlots.addLast(index);
        } else if (this.policy.getGenerationTiming() == GenerationTiming.ON_FREE) {
            this.generations[index] = this.policy.advanceGeneration(this.generations[index]);
        }

        this.columns.resetSlot(entity.getIndex());
    }

    /**
     * Grows the pool once by its growth ({@link PoolGrowth#getGrownCapacity}): the added slots get new entities from the factory and the column
     * defaults, the policy links them into the free list ({@link SlotPolicy#append}) and the capacity listeners are notified. A pool whose growth
     * accepts no requests ({@link PoolGrowth#acceptsRequests()}) does not grow.
     *
     * @return {@code true} if the pool grew, {@code false} if its growth adds no slot or accepts no requests
     * @throws IllegalStateException if the growth exceeds {@link #MAXIMUM_CAPACITY}
     */
    boolean grow() {
        if (!this.growth.acceptsRequests()) {
            return false;
        }

        int previousCapacity = this.capacity;
        int grownCapacity = this.growth.getGrownCapacity(previousCapacity);

        if (grownCapacity <= previousCapacity) {
            return false;
        }

        if (grownCapacity > MAXIMUM_CAPACITY) {
            throw Exceptions.newIllegalStateException("The pool growth to {0} slots exceeds the largest capacity {1}.",
                                                      grownCapacity, MAXIMUM_CAPACITY);
        }

        this.resize(grownCapacity);
        this.policy.append(this.freeSlots, previousCapacity + 1, grownCapacity);
        this.notifyCapacityChanged(previousCapacity);

        return true;
    }

    /**
     * Grows the pool to a capacity: the added slots get new entities from the factory and the column defaults, the policy links them into the
     * free list ({@link SlotPolicy#append}) and the capacity listeners are notified.
     *
     * @param capacity the capacity after the growth, above the current capacity, up to {@link #MAXIMUM_CAPACITY}
     * @throws IllegalArgumentException if the capacity is not above the current capacity or exceeds {@link #MAXIMUM_CAPACITY}
     * @throws IllegalStateException    if the pool's growth accepts no requests ({@link PoolGrowth#acceptsRequests()})
     */
    void grow(int capacity) {
        int previousCapacity = this.capacity;

        if (!this.growth.acceptsRequests()) {
            throw Exceptions.newIllegalStateException("The pool of {0} slots does not grow.", previousCapacity);
        }

        if (capacity <= previousCapacity || capacity > MAXIMUM_CAPACITY) {
            throw Exceptions.newIllegalArgumentException("The pool of {0} slots grows to {1}..{2} slots, not {3}.",
                                                         previousCapacity, previousCapacity + 1, MAXIMUM_CAPACITY, capacity);
        }

        this.resize(capacity);
        this.policy.append(this.freeSlots, previousCapacity + 1, capacity);
        this.notifyCapacityChanged(previousCapacity);
    }

    /**
     * Frees the slot of an allocated entity.
     *
     * @param entity the allocated entity of this pool
     * @throws IllegalArgumentException if the entity does not belong to this pool
     * @throws IllegalStateException    if the slot is already free
     */
    void free(@NotNull E entity) {
        int index = this.checkEntity(entity);

        if (!this.allocated[index]) {
            throw Exceptions.newIllegalStateException("The slot {0} is already free.", index);
        }

        this.usedSlots.remove(index);
        this.allocated[index] = false;

        if (this.policy.getGenerationTiming() == GenerationTiming.ON_FREE) {
            this.generations[index] = this.policy.advanceGeneration(this.generations[index]);
        }

        this.policy.release(this.freeSlots, index);
    }

    /**
     * Retires the slot of an allocated entity until it is released. The slot leaves the used slots and is not allocated: no iteration of the
     * used slots visits it and no reference resolves to it. Its generation advances with {@link GenerationTiming#ON_FREE}, and it is linked
     * after the last retired slot. Entity fields and columns keep their values.
     *
     * @param entity the allocated entity of this pool
     * @throws IllegalArgumentException if the entity does not belong to this pool
     * @throws IllegalStateException    if the slot is not allocated
     */
    void retire(@NotNull E entity) {
        int index = this.checkEntity(entity);

        if (!this.allocated[index]) {
            throw Exceptions.newIllegalStateException("The slot {0} is not allocated.", index);
        }

        this.usedSlots.remove(index);
        this.allocated[index] = false;
        this.retired[index]   = true;

        if (this.policy.getGenerationTiming() == GenerationTiming.ON_FREE) {
            this.generations[index] = this.policy.advanceGeneration(this.generations[index]);
        }

        this.retiredSlots.addLast(index);
    }

    /**
     * Releases a retired slot: it leaves the retired slots and the policy links it into the free list. The generation is not advanced again.
     *
     * @param entity the retired entity of this pool
     * @throws IllegalArgumentException if the entity does not belong to this pool
     * @throws IllegalStateException    if the slot is not retired
     */
    void release(@NotNull E entity) {
        int index = this.checkEntity(entity);

        if (!this.retired[index]) {
            throw Exceptions.newIllegalStateException("The slot {0} is not retired.", index);
        }

        this.retiredSlots.remove(index);
        this.retired[index] = false;
        this.policy.release(this.freeSlots, index);
    }

    /**
     * Frees every slot without the policy, for a restore: every slot is free, not retired and has generation {@code 0}, and the free, used and
     * retired lists are empty. Entity fields and column values keep their values; the scratch slot is released with its column entries at their
     * defaults. The caller then marks the allocated slots ({@link #restoreAllocated}) and links the free slots ({@link #restoreFree}).
     */
    void clear() {
        Arrays.fill(this.allocated, false);
        Arrays.fill(this.retired, false);
        Arrays.fill(this.generations, 0);

        this.freeSlots.clear();
        this.usedSlots.clear();
        this.retiredSlots.clear();

        this.resetScratch();
    }

    /**
     * Marks a slot allocated, for a restore: the slot is linked after the last used slot; the free list, generation and columns stay.
     *
     * @param index the entity index, the index base up to the base plus the capacity minus one
     * @throws IllegalStateException if the slot is already allocated
     */
    void restoreAllocated(int index) {
        int slot = this.toSlot(index);

        if (this.allocated[slot]) {
            throw Exceptions.newIllegalStateException("The slot {0} is already allocated.", slot);
        }

        this.allocated[slot] = true;
        this.usedSlots.addLast(slot);
    }

    /**
     * Links a free slot after the last free slot, for a restore; the used list, generation and columns stay.
     *
     * @param index the entity index, the index base up to the base plus the capacity minus one
     * @throws IllegalStateException if the slot is allocated or retired
     */
    void restoreFree(int index) {
        int slot = this.toSlot(index);

        if (this.allocated[slot] || this.retired[slot]) {
            throw Exceptions.newIllegalStateException("The slot {0} is allocated or retired.", slot);
        }

        this.freeSlots.addLast(slot);
    }


    /**
     * Creates a reference to an entity: the position of its slot ({@link SlotList}) and the slot's current generation.
     *
     * @param entity the entity of this pool
     * @return the created reference
     * @throws IllegalArgumentException if the entity is the scratch entity, which no reference names
     */
    public @NotNull EntityRef<E> createRef(@NotNull E entity) {
        int slot = this.toReferencedSlot(entity);

        return new EntityRef<>(slot, this.generations[slot]);
    }

    /**
     * Resolves a reference.
     *
     * @param reference the reference, or {@code null} for none
     * @return the entity if its slot is allocated and has the reference's generation, {@code null} otherwise
     */
    public @Nullable E resolve(@Nullable EntityRef<? extends E> reference) {
        return reference != null ? this.resolve(reference.getSlotIndex(), reference.getGeneration()) : null;
    }

    /**
     * Returns the {@code long} form of a reference to an entity ({@link EntityRef#encode()}) without creating the reference. Allocates nothing.
     *
     * @param entity the entity of this pool, or {@code null} for none
     * @return the encoded reference, {@link EntityRef#NONE} for none
     * @throws IllegalArgumentException if the entity is the scratch entity, which no reference names
     */
    public long encodeRef(@Nullable E entity) {
        if (entity == null) {
            return EntityRef.NONE;
        }

        int slot = this.toReferencedSlot(entity);

        return EntityRef.encode(slot, this.generations[slot]);
    }

    /**
     * Resolves the {@code long} form of a reference without decoding it into an object. Allocates nothing.
     *
     * @param encoded the encoded reference, {@link EntityRef#NONE} for none
     * @return the entity if its slot is allocated and has the reference's generation, {@code null} otherwise
     */
    public @Nullable E resolveEncoded(long encoded) {
        return encoded != EntityRef.NONE ? this.resolve(EntityRef.decodeSlotIndex(encoded), EntityRef.decodeGeneration(encoded)) : null;
    }

    private @Nullable E resolve(int slot, int generation) {
        if (slot < 1 || slot > this.capacity || !this.allocated[slot] || this.generations[slot] != generation) {
            return null;
        }

        return this.entities[slot - 1];
    }


    /**
     * Mixes this part of the simulation state into the hash, as the pass of a scope holds it.
     * <p>
     * Mixes the capacity, the free, used and retired lists (their ends, sizes and the next link of every slot), the allocation and retired flags
     * and the generations of the slots in ascending order, each array as a whole ({@link StateHash#mixInts}); then the entity fields of every
     * slot in ascending order ({@link Entity#contributeStateHash}), each slot into the lane of its position ({@link StateHash#startLanes()});
     * then the column values the pass holds, column by column over the slots ({@link ColumnTable#contributeStateHash}). The local columns and
     * the scratch slot stay out.
     *
     * @param hash  the hash being computed
     * @param scope the scope of the pass, {@link StateScope#SHARED} for the shared state hash or {@link StateScope#MACHINE} for the full one
     */
    @Override
    public void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope) {
        hash.mix(this.capacity);

        this.freeSlots.contributeStateHash(hash);
        this.usedSlots.contributeStateHash(hash);
        this.retiredSlots.contributeStateHash(hash);

        hash.mixBooleans(this.allocated, 1, this.capacity + 1);
        hash.mixBooleans(this.retired, 1, this.capacity + 1);
        hash.mixInts(this.generations, 1, this.capacity + 1);

        hash.startLanes();

        for (int slot = 0; slot < this.capacity; slot++) {
            this.entities[slot].contributeStateHash(hash.getLane(slot), scope);
        }

        hash.finishLanes();

        this.columns.contributeStateHash(hash, this.indexBase, this.capacity + this.indexBase, scope);
    }

    /**
     * Checks whether this part holds state its shared pass leaves out. The game asks its content, pools and systems once, after its systems are
     * attached ({@link Game#hasMachineState()}). A part made of other contributors answers for them too.
     * <p>
     * Checks the columns and the entities: a {@link StateScope#MACHINE} column, or an entity that holds machine state.
     *
     * @return {@code true} if this part holds state its shared pass leaves out, {@code false} otherwise
     */
    @Override
    public boolean hasMachineState() {
        for (int index = 0; index < this.columns.getCount(); index++) {
            if (this.columns.getKey(index).getScope() == StateScope.MACHINE) {
                return true;
            }
        }

        for (E entity : this.entities) {
            if (entity.hasMachineState()) {
                return true;
            }
        }

        return false;
    }

    /**
     * Tests whether the pool can be written concurrently with other parts of its game: every entity the factory created, the scratch entity
     * included, and every column the snapshot holds answer {@code true} ({@link Entity#canCaptureConcurrently()},
     * {@link ColumnTable#canCaptureConcurrently()}).
     *
     * @return {@code true} if the pool can be written concurrently with other parts, {@code false} otherwise
     */
    boolean canCaptureConcurrently() {
        return this.concurrentEntities && this.columns.canCaptureConcurrently();
    }

    /**
     * Writes the pool: its capacity, the allocation and retired flags and generations, the free, used and retired slot lists, every entity in
     * slot order, then the columns that are not local. The scratch entity is not written; its column entries are written at their defaults.
     *
     * @param writer the writer of the snapshot
     * @throws IllegalStateException if the scratch slot is held
     */
    void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        if (this.scratchHeld) {
            throw Exceptions.newIllegalStateException("The scratch slot of the pool is held while the snapshot is written.");
        }

        writer.writeInt(this.capacity);
        writer.writeBooleans(this.allocated);
        writer.writeBooleans(this.retired);
        writer.writeInts(this.generations);
        this.freeSlots.writeSnapshot(writer);
        this.usedSlots.writeSnapshot(writer);
        this.retiredSlots.writeSnapshot(writer);

        for (E entity : this.entities) {
            entity.writeSnapshot(writer);
        }

        this.columns.writeSnapshot(writer);
    }

    /**
     * Reads the pool back, replacing the slot state, every entity and the columns that are not local; the local columns keep their values. A
     * pool whose growth accepts requests ({@link PoolGrowth#acceptsRequests()}) takes the snapshot's capacity: slots above a smaller capacity are
     * dropped, and slots up to a larger one get new entities from the factory. Then the scratch slot is released with its column entries at their
     * defaults, and after a capacity change the capacity listeners are notified.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early or holds another capacity than a fixed pool's, another column or an unknown reference
     */
    void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        int previousCapacity = this.capacity;

        if (!this.growth.acceptsRequests()) {
            reader.readLength(this.capacity);
        } else {
            int snapshotCapacity = reader.readInt();

            if (snapshotCapacity < 0 || snapshotCapacity > MAXIMUM_CAPACITY) {
                throw Exceptions.newIOException("The state snapshot holds the pool capacity {0}, out of 0..{1}.", snapshotCapacity, MAXIMUM_CAPACITY);
            }

            if (snapshotCapacity != this.capacity) {
                this.resize(snapshotCapacity);
            }
        }

        reader.readBooleans(this.allocated);
        reader.readBooleans(this.retired);
        reader.readInts(this.generations);
        this.freeSlots.readSnapshot(reader);
        this.usedSlots.readSnapshot(reader);
        this.retiredSlots.readSnapshot(reader);

        for (E entity : this.entities) {
            entity.readSnapshot(reader);
        }

        this.columns.readSnapshot(reader);

        this.resetScratch();

        if (this.capacity != previousCapacity) {
            this.notifyCapacityChanged(previousCapacity);
        }
    }

    /**
     * Changes the capacity of the slot arrays, slot lists and columns; added slots get new entities from the factory. The caller links the added
     * slots ({@link #grow()}) or reads every slot state ({@link #readSnapshot}).
     */
    private void resize(int newCapacity) {
        int previousCapacity = this.capacity;

        this.capacity = newCapacity;
        this.entities = Arrays.copyOf(this.entities, newCapacity);
        this.columns.resize(newCapacity + this.indexBase);

        this.allocated   = Arrays.copyOf(this.allocated, newCapacity + 1);
        this.retired     = Arrays.copyOf(this.retired, newCapacity + 1);
        this.generations = Arrays.copyOf(this.generations, newCapacity + 1);
        this.freeSlots.resize(newCapacity);
        this.usedSlots.resize(newCapacity);
        this.retiredSlots.resize(newCapacity);

        this.createEntities(previousCapacity + 1, newCapacity);
    }

    private void notifyCapacityChanged(int previousCapacity) {
        for (PoolCapacityListener listener : this.capacityListeners) {
            listener.onCapacityChanged(this, previousCapacity);
        }
    }

    /**
     * Creates the entities of the slots from the first to the last slot position with the factory.
     */
    private void createEntities(int firstSlot, int lastSlot) {
        for (int slot = firstSlot; slot <= lastSlot; slot++) {
            this.entities[slot - 1] = this.createEntity(slot - 1 + this.indexBase);
        }
    }

    /**
     * Creates the entity of one index with the factory and checks that it has the index.
     */
    private @NotNull E createEntity(int index) {
        E entity = this.factory.create(index);

        if (entity.getIndex() != index) {
            throw Exceptions.newIllegalArgumentException("The entity factory created index {0} for slot {1}.", entity.getIndex(), index);
        }

        this.concurrentEntities &= entity.canCaptureConcurrently();

        return entity;
    }

    /**
     * Ends the hold of the scratch slot and resets its column entries to their defaults; does nothing for a pool without a scratch slot.
     */
    private void resetScratch() {
        if (this.scratch == null) {
            return;
        }

        this.columns.resetAllColumns(SCRATCH_INDEX);

        this.scratchHeld = false;
    }

    /**
     * Returns the position of a slot in the slot arrays and lists, {@code 1} up to the capacity, from its entity index.
     */
    private int toSlot(int index) {
        return index - this.indexBase + 1;
    }

    /**
     * Returns the slot position of an entity for a reference; the scratch entity has none.
     */
    private int toReferencedSlot(@NotNull E entity) {
        if (entity == this.scratch) {
            throw Exceptions.newIllegalArgumentException("The scratch entity of the pool has no reference.");
        }

        return this.toSlot(entity.getIndex());
    }

    private int checkEntity(@NotNull E entity) {
        if (!this.contains(entity)) {
            throw Exceptions.newIllegalArgumentException("The entity of index {0} does not belong to this pool.", entity.getIndex());
        }

        return this.toSlot(entity.getIndex());
    }

    private int checkFirstFree(@NotNull E entity) {
        int index = this.checkEntity(entity);

        if (index != this.freeSlots.getFirst()) {
            throw Exceptions.newIllegalStateException("The slot {0} is not the first free slot.", index);
        }

        if (this.retired[index]) {
            throw Exceptions.newIllegalStateException("The first free slot {0} is retired.", index);
        }

        if (this.allocated[index] && this.policy.getAllocatedSlotRule() == AllocatedSlotRule.REFUSE) {
            throw Exceptions.newIllegalStateException("The first free slot {0} is already allocated.", index);
        }

        return index;
    }
}
