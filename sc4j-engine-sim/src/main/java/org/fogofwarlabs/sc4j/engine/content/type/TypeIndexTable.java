package org.fogofwarlabs.sc4j.engine.content.type;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Maps identities, compared by reference, to their {@code int} registry indices with open addressing over their lookup keys
 * ({@link ContentType#getLookupKey()}), without boxing. The table only grows; a lookup allocates nothing. The slot an identity lands in never
 * affects a result, only how fast it is found.
 */
final class TypeIndexTable {
    /**
     * The value of an identity that is not in the table.
     */
    static final int NO_VALUE = -1;

    /**
     * The number of slots of an empty table, a power of two.
     */
    private static final int INITIAL_SLOT_COUNT = 16;
    /**
     * The odd multiplier that spreads the lookup keys over the slots (the golden ratio in 32 bits).
     */
    private static final int HASH_MULTIPLIER = 0x9E3779B9;
    /**
     * The table grows when more than one slot in this many is used.
     */
    private static final int SLOTS_PER_ENTRY = 2;

    private @Nullable ContentType @NotNull [] keys;
    private int @NotNull [] values;
    private int size;

    /**
     * Creates a {@link TypeIndexTable} instance without entries.
     */
    TypeIndexTable() {
        this.keys   = new ContentType[INITIAL_SLOT_COUNT];
        this.values = new int[INITIAL_SLOT_COUNT];
        this.size   = 0;
    }

    /**
     * Returns the value of an identity.
     *
     * @param key the identity
     * @return the value, or {@link #NO_VALUE} if the identity is not in the table
     */
    int get(@NotNull ContentType key) {
        ContentType[] slots = this.keys;
        int mask = slots.length - 1;
        int slot = (key.getLookupKey() * HASH_MULTIPLIER) & mask;

        while (true) {
            ContentType stored = slots[slot];

            if (stored == key) {
                return this.values[slot];
            }

            if (stored == null) {
                return NO_VALUE;
            }

            slot = (slot + 1) & mask;
        }
    }

    /**
     * Adds an identity that is not in the table yet.
     *
     * @param key   the identity
     * @param value the value, not {@link #NO_VALUE}
     */
    void add(@NotNull ContentType key, int value) {
        if ((this.size + 1) * SLOTS_PER_ENTRY > this.keys.length) {
            this.grow();
        }

        this.insert(key, value);
        this.size++;
    }

    private void grow() {
        ContentType[] oldKeys = this.keys;
        int[] oldValues = this.values;

        this.keys   = new ContentType[oldKeys.length * 2];
        this.values = new int[oldKeys.length * 2];

        for (int slot = 0; slot < oldKeys.length; slot++) {
            ContentType key = oldKeys[slot];

            if (key != null) {
                this.insert(key, oldValues[slot]);
            }
        }
    }

    private void insert(@NotNull ContentType key, int value) {
        int mask = this.keys.length - 1;
        int slot = (key.getLookupKey() * HASH_MULTIPLIER) & mask;

        while (this.keys[slot] != null) {
            slot = (slot + 1) & mask;
        }

        this.keys[slot]   = key;
        this.values[slot] = value;
    }
}
