package org.fogofwarlabs.sc4j.engine.entity.pool;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.column.Column;
import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnTable;
import org.fogofwarlabs.sc4j.engine.entity.Entity;
import org.fogofwarlabs.sc4j.engine.entity.EntityFactory;
import org.fogofwarlabs.sc4j.engine.entity.EntityRef;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;

/**
 * Holds a number of entity slots, the capacity, with their generations and columns: the read view of the entities of one kind. Every system reads
 * a pool ({@link org.fogofwarlabs.sc4j.engine.game.Game#getPool}); only the owner of the kind changes which slots are allocated, through the
 * {@link EntityAllocator} it holds, so no caller frees a unit past its lifecycle.
 * <p>
 * The entities of the slots have the indices from the index base up ({@link #getIndexBase()}): {@code 1} up to the capacity by default, {@code 0}
 * up to the capacity minus one in a zero-based pool. The capacity is fixed unless the pool grows ({@link PoolGrowth}): a growable pool adds slots
 * while its game runs, and its capacity is part of its state hash and snapshot.
 * <p>
 * Lifecycle, in this fixed order (the operations are those of the allocator):
 * <ul>
 *     <li>Creation: the factory creates every slot object in ascending index order, the columns are created in
 *     registration order with every value at its default, and the policy links every slot into the free list.</li>
 *     <li>Allocation, in two steps: the allocating system takes the first free slot ({@link #getFirstFree()}), initializes its entity fields and then
 *     commits it ({@link EntityAllocator#commit}); with {@link GenerationTiming#ON_INITIALIZE} it advances the generation
 *     ({@link EntityAllocator#advanceGeneration}) between the two. The commit lets the policy unlink the slot from the free list, marks it allocated,
 *     links it after the last used slot and resets its {@link org.fogofwarlabs.sc4j.engine.column.ColumnReset#ON_ALLOCATE} columns in registration
 *     order. An initialization that fails before the commit leaves the slot free. {@link EntityAllocator#allocate()} does the steps at once and
 *     leaves the entity fields as they are. A first free slot that is already allocated is refused or handed out again in its place, as the policy's
 *     rule says ({@link AllocatedSlotRule}); a first free slot that is retired is refused under either rule.</li>
 *     <li>{@link EntityAllocator#free}: unlinks the slot from the used slots, marks it free, advances its generation with
 *     {@link GenerationTiming#ON_FREE} and lets the policy link it into the free list. Columns and entity fields keep their values.</li>
 *     <li>{@link EntityAllocator#retire} and {@link EntityAllocator#release}, the two steps of a free that keeps the slot for a while (a unit
 *     that plays its death): the retire unlinks the slot from the used slots, marks it unallocated, advances its generation with
 *     {@link GenerationTiming#ON_FREE} and links it after the last retired slot; the release unlinks it from the retired slots and lets the
 *     policy link it into the free list. A retired slot is in no iteration of the used slots and no reference resolves to it, but it is not
 *     free either: its entity keeps its fields and columns for the presentation ({@link #getFirstRetired()}).</li>
 * </ul>
 * The used slots are listed in allocation order; systems iterate them from the first to the last used slot ({@link #getFirstUsed()},
 * {@link #getNextUsed}), so the iteration order is the same in every run. The slot lists themselves are seen only by the slot policy.
 * <p>
 * The free list belongs to the policy ({@link SlotPolicy}, link contract): of its links the pool reads only the first index and the next index of
 * a free slot a caller names ({@link #getFirstFree()}, {@link #getNextFree}), and writes them only through the policy's calls, a clear and a
 * restored free slot. The commit, the free, the retire and the release leave the free-list links of their slot to the policy, so the links of
 * an allocated or retired slot are the policy's, and the state hash and the snapshot take every link as it is.
 * <p>
 * A reference ({@link EntityRef}) names a slot and its generation, so a reference kept after the entity was freed resolves to nothing.
 * <p>
 * A part of the game that sizes arrays of its own by the capacity, such as a system with per-slot state, registers a capacity listener
 * ({@link #addCapacityListener}): the pool notifies its listeners in registration order after every growth and after a snapshot restore that
 * changed the capacity, so they resize their arrays before the next allocation and before they read their own part of the snapshot.
 * <p>
 * The slot accessors that take an index ({@link #get(int)}, {@link #isAllocated(int)}, the generation accessors) are the
 * documented {@code int} form of the pool: the entity index identifies a slot inside its pool, as a saved game or a mod's
 * view of the pool in its own memory layout reads it; every other engine API names the entity.
 * <p>
 * A pool holds game state only. A one-based pool may have a scratch slot ({@link EntityAllocator},
 * {@link org.fogofwarlabs.sc4j.engine.game.GameDefinition.Builder#setScratchSlot}): a stand-in entity under index {@code 0}, which names no
 * slot, for a game whose entities keep their state in columns and that asks a type or placement question about an entity that does not exist
 * yet. The game takes it ({@link #acquireScratch()}), fills its columns and entity fields, asks its question and releases it
 * ({@link #releaseScratch}). The pool never allocates, lists, references or counts it: it is in no slot list and no iteration, {@link #contains}
 * and the references never name it, and the capacity and the allocated count leave it out. The policy never sees it, so it never moves the slot
 * order the policy steers. The state hash leaves it out and the snapshot holds nothing of it: no slot state or entity, and its column entries,
 * which the snapshot writes with the whole columns, are at their defaults whenever it is not held, since the pool resets them when the game
 * releases it, when the pool is cleared and after a snapshot is read, and refuses to write a snapshot while it is held. Its entity fields are
 * outside the state hash and the snapshot and keep what an earlier use wrote, also across a restore, so a question writes every entity field it
 * reads after {@link #acquireScratch()}. A stand-in of a pool without a scratch slot stays outside the pool: the game creates it with the kind's
 * factory under an index no slot of the pool has or gets and keeps it itself, and it reads and writes no column.
 *
 * @param <E> the entity type
 */
public final class EntityPool<E extends Entity> implements StateHashContributor {
    /**
     * The largest capacity: the slot arrays, which hold one entry more than the capacity, fit the largest array length of the virtual machine
     * ({@code Integer.MAX_VALUE - 8}), and every slot index fits an encoded reference ({@link EntityRef#MAXIMUM_SLOT_INDEX}). A column of several
     * values per slot bounds the capacity of its pool further when it is created or resized.
     */
    public static final int MAXIMUM_CAPACITY = Integer.MAX_VALUE - 9;

    /**
     * The listeners of a pool without listeners.
     */
    private static final @NotNull PoolCapacityListener @NotNull [] NO_LISTENERS = new PoolCapacityListener[0];

    /**
     * The entity index of the scratch slot: the index below the first slot of a one-based pool, which names no slot.
     */
    private static final int SCRATCH_INDEX = 0;

    private final int indexBase;
    private final @NotNull EntityFactory<? extends E> factory;
    private final @NotNull SlotPolicy policy;
    private final @NotNull PoolGrowth growth;

    private int capacity;
    private @NotNull E @NotNull [] entities;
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
     * Creates an {@link EntityPool} instance of a fixed capacity with one-based indices, without scratch slot and with every slot free; its
     * {@link EntityAllocator} creates it.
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
     * Creates an {@link EntityPool} instance with every slot free; its {@link EntityAllocator} creates it. The factory creates the scratch entity
     * of a pool with a scratch slot first, then the slot entities, in ascending index order.
     *
     * @param capacity    the number of slots, {@code 0} up to {@link #MAXIMUM_CAPACITY}
     * @param indexBase   the index of the first slot's entity, {@code 0} or {@code 1}
     * @param scratchSlot {@code true} for a pool with a scratch slot ({@link #acquireScratch()}), which is one-based
     * @param factory     creates the entity object of each slot and of the scratch slot
     * @param policy      decides the order of the free slots and the generation rule
     * @param growth      decides how the pool grows, {@link PoolGrowth#FIXED} for a pool that never grows
     * @param columns     the column keys in declaration order
     * @throws IllegalArgumentException if the capacity or the index base is out of range, a zero-based pool has a scratch slot, a column is listed twice or the factory creates an entity with another index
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
        this.entities = (E[]) new Entity[capacity];
        this.columns  = new ColumnTable(columns, capacity + indexBase);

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
     * @return the number of slots; a growable pool's capacity changes while its game runs ({@link PoolGrowth})
     */
    public int getCapacity() {
        return this.capacity;
    }

    /**
     * @return the index of the first slot's entity: {@code 1} by default, {@code 0} for a zero-based pool; the slots' entities have the indices from the base up to the base plus the capacity minus one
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
     * @return {@code true} if the scratch slot is acquired ({@link #acquireScratch()}) and not released since, {@code false} otherwise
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
     * Checks whether a slot is retired: freed for the game but kept until it is released ({@link EntityAllocator#retire}).
     *
     * @param index the entity index, the index base up to the base plus the capacity minus one
     * @return {@code true} if the slot is retired, {@code false} otherwise
     */
    public boolean isRetired(int index) {
        return this.retired[this.toSlot(index)];
    }

    /**
     * Returns the generation of a slot: {@code 0} for a new slot, then advanced by the generation rule of the policy.
     *
     * @param index the entity index, the index base up to the base plus the capacity minus one
     * @return the generation
     */
    public int getGeneration(int index) {
        return this.generations[this.toSlot(index)];
    }

    /**
     * Sets the generation of a slot as it is, for example when a saved game is restored.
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
    public @Nullable E getFirstFree() {
        int index = this.freeSlots.getFirst();

        return index == SlotList.NONE ? null : this.entities[index - 1];
    }

    /**
     * Returns the free slot after a free slot, in the order the next allocations take them.
     *
     * @param entity the entity of a free slot of this pool
     * @return the entity of the next free slot, or {@code null} after the last one
     */
    public @Nullable E getNextFree(@NotNull E entity) {
        int index = this.freeSlots.getNext(this.toSlot(entity.getIndex()));

        return index == SlotList.NONE ? null : this.entities[index - 1];
    }

    /**
     * Returns the first allocated slot, where an iteration of the used slots in allocation order starts. Allocates nothing.
     *
     * @return the entity of the first allocated slot, or {@code null} if no slot is allocated
     */
    public @Nullable E getFirstUsed() {
        int index = this.usedSlots.getFirst();

        return index == SlotList.NONE ? null : this.entities[index - 1];
    }

    /**
     * Returns the allocated slot after an allocated slot, in allocation order. A slot freed since has no next slot, so an iteration that may
     * free the current entity takes the next one first. Allocates nothing.
     *
     * @param entity the entity of an allocated slot of this pool
     * @return the entity of the next allocated slot, or {@code null} after the last one
     */
    public @Nullable E getNextUsed(@NotNull E entity) {
        int index = this.usedSlots.getNext(this.toSlot(entity.getIndex()));

        return index == SlotList.NONE ? null : this.entities[index - 1];
    }

    /**
     * Returns the first retired slot, where an iteration of the retired slots in retire order starts: the slots the presentation still shows,
     * such as dying units. Allocates nothing.
     *
     * @return the entity of the first retired slot, or {@code null} if no slot is retired
     */
    public @Nullable E getFirstRetired() {
        int index = this.retiredSlots.getFirst();

        return index == SlotList.NONE ? null : this.entities[index - 1];
    }

    /**
     * Returns the retired slot after a retired slot, in retire order. A slot released since has no next slot, so an iteration that may release
     * the current entity takes the next one first. Allocates nothing.
     *
     * @param entity the entity of a retired slot of this pool
     * @return the entity of the next retired slot, or {@code null} after the last one
     */
    public @Nullable E getNextRetired(@NotNull E entity) {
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
     * Returns a column of this pool. A system calls this once, when it is attached, and keeps the column.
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
     * Registers a listener that is notified after every change of the capacity: a growth, or a snapshot restore that changed the capacity. A
     * part of the game that sizes arrays of its own by the capacity registers when it attaches; listeners are notified in registration order.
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
     * Takes the entity of the scratch slot for one question about an entity that does not exist yet, such as a type question or a placement
     * preview: the caller fills its columns and entity fields, asks the question and releases it ({@link #releaseScratch}). Every column entry of
     * the entity is at its default. Its entity fields are outside the state hash and the snapshot and keep what an earlier use wrote, also across
     * a restore, so the caller writes every entity field the question reads.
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
        E entity = this.getFirstFree();

        if (entity == null && this.grow()) {
            entity = this.getFirstFree();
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
     * Advances the generation of the first free slot, which the allocating system initializes and has not committed yet.
     *
     * @param entity the entity of the first free slot
     * @throws IllegalArgumentException if the entity does not belong to this pool
     * @throws IllegalStateException    if the policy advances generations on free, or the entity is not the first free slot, or is retired, or is allocated and the policy refuses it
     */
    void advanceGeneration(@NotNull E entity) {
        if (this.policy.getGenerationTiming() != GenerationTiming.ON_INITIALIZE) {
            throw Exceptions.newIllegalStateException("The pool policy advances generations on free.");
        }

        int index = this.checkFirstFree(entity);

        this.generations[index] = this.policy.advanceGeneration(this.generations[index]);
    }

    /**
     * Commits the allocation of the first free slot after the allocating system initialized it: the policy unlinks it from the free list, the slot is
     * marked allocated and linked after the last used slot, and its {@link org.fogofwarlabs.sc4j.engine.column.ColumnReset#ON_ALLOCATE} columns are
     * reset. A slot that is already allocated stays where it is among the used slots, as {@link AllocatedSlotRule#REUSE} says.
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
     * defaults, the policy links them into the free list ({@link SlotPolicy#append}) and the capacity listeners are notified.
     *
     * @return {@code true} if the pool grew, {@code false} if its growth adds no slot
     * @throws IllegalStateException if the growth exceeds {@link #MAXIMUM_CAPACITY}
     */
    boolean grow() {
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
     * Grows the pool to a capacity at once: the added slots get new entities from the factory and the column defaults, the policy links them
     * into the free list ({@link SlotPolicy#append}) and the capacity listeners are notified.
     *
     * @param capacity the capacity after the growth, above the current capacity, up to {@link #MAXIMUM_CAPACITY}
     * @throws IllegalArgumentException if the capacity is not above the current capacity or exceeds {@link #MAXIMUM_CAPACITY}
     * @throws IllegalStateException    if the pool does not grow ({@link PoolGrowth#FIXED})
     */
    void grow(int capacity) {
        int previousCapacity = this.capacity;

        if (this.growth == PoolGrowth.FIXED) {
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
     * Retires the slot of an allocated entity: the first step of a free that keeps the slot until it is released. The slot leaves the used
     * slots and is no longer allocated, so no iteration of the used slots visits it and no reference resolves to it; its generation advances
     * with {@link GenerationTiming#ON_FREE}, and it is linked after the last retired slot. Entity fields and columns keep their values.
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
     * Releases a retired slot: it leaves the retired slots and the policy links it into the free list. The generation advanced when it was
     * retired.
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
     * Frees every slot without the policy, for example before a saved game is restored: every slot is unallocated and not retired with
     * generation {@code 0}, and the free, used and retired lists are empty. Entity fields and the column values of the slots keep their values;
     * the scratch slot is released with every column entry at its default. The caller then marks the restored slots ({@link #restoreAllocated})
     * and links the free slots ({@link #restoreFree}).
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
     * Marks a slot allocated as it is, for example when a saved game is restored: the slot is linked after the last used slot; the free list, the
     * generation and the columns are not changed.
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
     * Links a free slot after the last free slot as it is, for example when a saved game is restored; the used list, the generation and
     * the columns are not changed.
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
     * Returns the {@code long} form of a reference to an entity without creating the reference, for a codec or a reference column that
     * stores references as values ({@link EntityRef#encode()}). Allocates nothing.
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
     * Resolves the {@code long} form of a reference without decoding it into an object, for a codec or a reference column. Allocates nothing.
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
     * Mixes this part of the simulation state into the hash: the capacity, the ends and sizes of the free, used and retired lists, then for
     * every slot in ascending order its allocation and retired flags, generation, links, entity fields and shared column values; the local
     * columns ({@link ColumnTable}) and the scratch slot stay out.
     *
     * @param hash the hash being computed
     */
    @Override
    public void contributeStateHash(@NotNull StateHash hash) {
        hash.mix(this.capacity);
        hash.mix(this.freeSlots.getFirst());
        hash.mix(this.freeSlots.getLast());
        hash.mix(this.freeSlots.getSize());
        hash.mix(this.usedSlots.getFirst());
        hash.mix(this.usedSlots.getLast());
        hash.mix(this.usedSlots.getSize());
        hash.mix(this.retiredSlots.getFirst());
        hash.mix(this.retiredSlots.getLast());
        hash.mix(this.retiredSlots.getSize());

        for (int index = 1; index <= this.capacity; index++) {
            hash.mixBoolean(this.allocated[index]);
            hash.mixBoolean(this.retired[index]);
            hash.mix(this.generations[index]);
            hash.mix(this.freeSlots.getNext(index));
            hash.mix(this.usedSlots.getNext(index));
            hash.mix(this.retiredSlots.getNext(index));

            this.entities[index - 1].contributeStateHash(hash);
            this.columns.contributeStateHash(hash, index - 1 + this.indexBase);
        }
    }

    /**
     * Writes the pool: its capacity, the allocation and retired flags and generations, the free, the used and the retired slot lists, every
     * entity in slot order, then the shared columns. The scratch entity is not written, and the columns hold its entries at their defaults.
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
     * Reads the pool back, replacing the slot state, every entity and the shared columns; the local columns keep their values. A growable pool
     * takes the capacity of the snapshot: the slots above a smaller capacity and their entities are dropped, and the slots up to a larger one get
     * new entities from the factory before their values are read. Then the scratch slot is released with every column entry at its default, and
     * after a change of the capacity the capacity listeners are notified.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early or holds another capacity than a fixed pool's, another column or an unknown reference
     */
    void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        int previousCapacity = this.capacity;

        if (this.growth == PoolGrowth.FIXED) {
            reader.readLength(this.capacity);
        } else {
            int snapshotCapacity = reader.readInt();

            if (snapshotCapacity < 0 || snapshotCapacity > MAXIMUM_CAPACITY) {
                throw Exceptions.newIOException("The state snapshot holds the pool capacity {0}, out of 0..{1}.",
                                                snapshotCapacity, MAXIMUM_CAPACITY);
            }

            this.resize(snapshotCapacity);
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
     * Changes the capacity: the slot arrays, the slot lists and the columns follow it, and the added slots get new entities from the factory. The
     * caller links the added slots ({@link #grow()}) or reads every slot state ({@link #readSnapshot}).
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

        return entity;
    }

    /**
     * Ends the hold of the scratch slot and resets every column entry of the scratch entity to its default; nothing for a pool without one.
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
     * Returns the position of the slot of an entity a reference names; the scratch entity has no slot a reference names.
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
