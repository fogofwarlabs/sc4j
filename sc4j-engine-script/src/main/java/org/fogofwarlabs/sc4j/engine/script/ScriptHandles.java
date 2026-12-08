package org.fogofwarlabs.sc4j.engine.script;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.Map;

/**
 * Holds the host objects that the scripts of one machine reach by handle: a script keeps a handle (a positive number) and passes it back to a
 * host function, which finds the object ({@link ScriptCall#getObject}); a script never holds a Java reference. A pool belongs to its machine
 * ({@link ScriptMachine#createHandles}), which keeps the pool in its snapshots, its state snapshot and its state hash; a trap that returns the
 * machine to its recovery point and a restored snapshot restore the slots of the pool too, so the pool fits the restored scripts and a handle
 * that the host kept from after the restored state is no longer valid.
 * <p>
 * Thread: a pool is not thread-safe. Its owner uses it on its own thread between the calls of the machine, and host functions use it on the
 * machine's thread during a call; both never at once, as the owner waits for every call.
 * <p>
 * A handle names a slot and the generation of the slot: removing an object frees its slot and advances the generation, so an old handle
 * finds nothing after the slot is reused. A slot whose generation has taken every value is retired instead of freed, so a handle never names
 * a later object. One object has one handle while it stays in the pool. Free slots are reused last freed first, so the same calls give the
 * same handles on every machine.
 *
 * @param <T> the type of the host objects
 */
public final class ScriptHandles<T> {
    /**
     * The handle that names no object.
     */
    public static final int NO_HANDLE = 0;

    /**
     * The number of bits of a handle that hold the slot.
     */
    private static final int SLOT_BITS = 20;
    /**
     * The largest number of slots of a pool.
     */
    private static final int MAXIMUM_SLOT_COUNT = (1 << SLOT_BITS) - 1;
    /**
     * The mask of the slot bits of a handle.
     */
    private static final int SLOT_MASK = (1 << SLOT_BITS) - 1;
    /**
     * The mask of a generation, which keeps the handles positive; a slot that is emptied at this generation is retired.
     */
    private static final int GENERATION_MASK = (1 << (Integer.SIZE - 1 - SLOT_BITS)) - 1;
    private static final int INITIAL_CAPACITY = 16;

    /**
     * Holds a copy of the slots of a pool, for an in-memory snapshot of its machine ({@link ScriptSnapshot}).
     */
    static final class State {
        private @Nullable Object @NotNull [] objects;
        private int @NotNull [] generations;
        private int @NotNull [] freeSlots;

        private int slotCount;
        private int freeCount;

        State() {
            this.objects     = new Object[0];
            this.generations = new int[0];
            this.freeSlots   = new int[0];

            this.slotCount = 0;
            this.freeCount = 0;
        }
    }

    private static int encodeHandle(int slot, int generation) {
        return generation << SLOT_BITS | slot + 1;
    }


    private final @NotNull ScriptHandleCodec<T> codec;
    private final @NotNull Map<@NotNull T, @NotNull Integer> handlesByObject;

    private @Nullable Object @NotNull [] objects;
    private int @NotNull [] generations;
    private int @NotNull [] freeSlots;

    private int slotCount;
    private int freeCount;

    ScriptHandles(@NotNull ScriptHandleCodec<T> codec) {
        this.codec           = codec;
        this.handlesByObject = new IdentityHashMap<>();

        this.objects     = new Object[INITIAL_CAPACITY];
        this.generations = new int[INITIAL_CAPACITY];
        this.freeSlots   = new int[INITIAL_CAPACITY];

        this.slotCount = 0;
        this.freeCount = 0;
    }

    /**
     * @return the number of objects in the pool
     */
    public int getCount() {
        return this.handlesByObject.size();
    }


    /**
     * Adds an object to the pool unless it is in the pool already.
     *
     * @param object the host object
     * @return the handle of the object, the same one while it stays in the pool
     * @throws IllegalStateException if the pool is full
     */
    public int addObject(@NotNull T object) {
        Integer existing = this.handlesByObject.get(object);

        if (existing != null) {
            return existing;
        }

        int slot;

        if (this.freeCount > 0) {
            slot = this.freeSlots[--this.freeCount];
        } else {
            if (this.slotCount == MAXIMUM_SLOT_COUNT) {
                throw Exceptions.newIllegalStateException("The handle pool holds {0} objects, its limit", MAXIMUM_SLOT_COUNT);
            }

            slot = this.slotCount++;

            this.ensureCapacity(this.slotCount);
        }

        int handle = encodeHandle(slot, this.generations[slot]);

        this.objects[slot] = object;
        this.handlesByObject.put(object, handle);

        return handle;
    }

    /**
     * Finds the object of a handle.
     *
     * @param handle the handle
     * @return the object, or {@code null} if the handle is {@link #NO_HANDLE}, names no slot, or its object was removed
     */
    @SuppressWarnings("unchecked")
    public @Nullable T findObject(int handle) {
        int slot = (handle & SLOT_MASK) - 1;

        if (handle <= NO_HANDLE || slot < 0 || slot >= this.slotCount || this.generations[slot] != handle >>> SLOT_BITS) {
            return null;
        }

        return (T) this.objects[slot];
    }

    /**
     * Finds the handle of an object.
     *
     * @param object the host object
     * @return the handle, or {@link #NO_HANDLE} if the object is not in the pool
     */
    public int findHandle(@NotNull T object) {
        Integer handle = this.handlesByObject.get(object);

        return handle != null ? handle : NO_HANDLE;
    }

    /**
     * Removes an object from the pool: its handle finds nothing from now on. The slot is freed for another object, or retired when its
     * generation has taken every value.
     *
     * @param object the host object
     * @return {@code true} if the object was in the pool, {@code false} otherwise
     */
    public boolean removeObject(@NotNull T object) {
        Integer handle = this.handlesByObject.remove(object);

        if (handle == null) {
            return false;
        }

        int slot = (handle & SLOT_MASK) - 1;

        this.objects[slot] = null;

        if (this.generations[slot] == GENERATION_MASK) {
            return true;
        }

        this.generations[slot]++;

        this.freeSlots[this.freeCount++] = slot;

        return true;
    }

    /**
     * Copies the slots into the state of a snapshot.
     *
     * @param state the state, whose arrays are reused when they are large enough
     */
    void captureState(@NotNull State state) {
        if (state.objects.length < this.slotCount) {
            state.objects     = new Object[this.objects.length];
            state.generations = new int[this.generations.length];
            state.freeSlots   = new int[this.freeSlots.length];
        }

        System.arraycopy(this.objects, 0, state.objects, 0, this.slotCount);
        System.arraycopy(this.generations, 0, state.generations, 0, this.slotCount);
        System.arraycopy(this.freeSlots, 0, state.freeSlots, 0, this.freeCount);

        state.slotCount = this.slotCount;
        state.freeCount = this.freeCount;
    }

    /**
     * Replaces the slots with the state of a snapshot.
     *
     * @param state the state
     */
    @SuppressWarnings("unchecked")
    void restoreState(@NotNull State state) {
        this.ensureCapacity(state.slotCount);

        Arrays.fill(this.objects, null);
        Arrays.fill(this.generations, 0);
        System.arraycopy(state.objects, 0, this.objects, 0, state.slotCount);
        System.arraycopy(state.generations, 0, this.generations, 0, state.slotCount);
        System.arraycopy(state.freeSlots, 0, this.freeSlots, 0, state.freeCount);

        this.slotCount = state.slotCount;
        this.freeCount = state.freeCount;

        this.handlesByObject.clear();

        for (int slot = 0; slot < this.slotCount; slot++) {
            if (this.objects[slot] != null) {
                this.handlesByObject.put((T) this.objects[slot], encodeHandle(slot, this.generations[slot]));
            }
        }
    }

    /**
     * Writes the slots into a state snapshot, the objects through the codec of the pool.
     *
     * @param writer the writer of the snapshot
     */
    @SuppressWarnings("unchecked")
    void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        writer.writeInts(Arrays.copyOf(this.generations, this.slotCount));

        for (int slot = 0; slot < this.slotCount; slot++) {
            if (writer.writePresence(this.objects[slot])) {
                this.codec.writeObject(writer, (T) this.objects[slot]);
            }
        }

        writer.writeInts(Arrays.copyOf(this.freeSlots, this.freeCount));
    }

    /**
     * Reads the slots that {@link #writeSnapshot} wrote, replacing the current ones.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early, names no object of the reading game, holds an object twice or holds an invalid slot
     */
    void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        State state = new State();

        state.generations = reader.readIntArray();
        state.slotCount   = state.generations.length;
        state.objects     = new Object[state.slotCount];

        if (state.slotCount > MAXIMUM_SLOT_COUNT) {
            throw Exceptions.newIOException("The state snapshot holds {0} handle slots, more than {1}.", state.slotCount, MAXIMUM_SLOT_COUNT);
        }

        Map<Object, Boolean> readObjects = new IdentityHashMap<>();

        for (int slot = 0; slot < state.slotCount; slot++) {
            if ((state.generations[slot] & ~GENERATION_MASK) != 0) {
                throw Exceptions.newIOException("The state snapshot holds the invalid handle generation {0}.", state.generations[slot]);
            }

            if (reader.readBoolean()) {
                state.objects[slot] = this.codec.readObject(reader);

                if (readObjects.put(state.objects[slot], Boolean.TRUE) != null) {
                    throw Exceptions.newIOException("The state snapshot holds the host object of handle slot {0} twice.", slot);
                }
            }
        }

        state.freeSlots = reader.readIntArray();
        state.freeCount = state.freeSlots.length;

        boolean[] freed = new boolean[state.slotCount];

        for (int index = 0; index < state.freeCount; index++) {
            int slot = state.freeSlots[index];

            if (slot < 0 || slot >= state.slotCount || state.objects[slot] != null || freed[slot]) {
                throw Exceptions.newIOException("The state snapshot holds the invalid free handle slot {0}.", slot);
            }

            freed[slot] = true;
        }

        for (int slot = 0; slot < state.slotCount; slot++) {
            if (state.objects[slot] == null && !freed[slot] && state.generations[slot] != GENERATION_MASK) {
                throw Exceptions.newIOException("The state snapshot holds the empty handle slot {0}, which is neither free nor retired.", slot);
            }
        }

        this.restoreState(state);
    }

    /**
     * Mixes the slots into a state hash: their number, generations and occupancy and the free slots, not the objects.
     *
     * @param hash the hash being computed
     */
    void contributeStateHash(@NotNull StateHash hash) {
        hash.mix(this.slotCount);

        for (int slot = 0; slot < this.slotCount; slot++) {
            hash.mix(this.generations[slot]);
            hash.mixBoolean(this.objects[slot] != null);
        }

        hash.mix(this.freeCount);

        for (int index = 0; index < this.freeCount; index++) {
            hash.mix(this.freeSlots[index]);
        }
    }

    private void ensureCapacity(int slotCount) {
        if (slotCount <= this.objects.length) {
            return;
        }

        int capacity = Math.max(slotCount, this.objects.length * 2);

        this.objects     = Arrays.copyOf(this.objects, capacity);
        this.generations = Arrays.copyOf(this.generations, capacity);
        this.freeSlots   = Arrays.copyOf(this.freeSlots, capacity);
    }
}
