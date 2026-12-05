package org.fogofwarlabs.sc4j.base.collection;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds one entry per slot, {@code 0} up to the slot count minus one, filled while the table is open and read after it is {@link #freeze frozen}:
 * the storage of a registry whose entries are found by an int key, such as the command types of a command stream or the behaviors of the order
 * types of a content. A lookup is an array read and allocates nothing.
 *
 * @param <T> the entry type
 */
public final class FrozenSlotTable<T> {
    private final @Nullable Object @NotNull [] entries;

    private boolean frozen;

    /**
     * Creates an open {@link FrozenSlotTable} instance without entries.
     *
     * @param slotCount the number of slots, at least {@code 0}
     * @throws IllegalArgumentException if the count is negative
     */
    public FrozenSlotTable(int slotCount) {
        if (slotCount < 0) {
            throw Exceptions.newIllegalArgumentException("Invalid slot count: {0}", slotCount);
        }

        this.entries = new Object[slotCount];

        this.frozen = false;
    }

    /**
     * @return the number of slots
     */
    public int getSlotCount() {
        return this.entries.length;
    }

    /**
     * @return {@code true} if the registration has ended, {@code false} otherwise
     */
    public boolean isFrozen() {
        return this.frozen;
    }


    /**
     * Finds the entry of a slot.
     *
     * @param slot the slot, any value
     * @return the entry, or {@code null} if the slot has none or lies outside the table
     */
    @SuppressWarnings("unchecked")
    public @Nullable T find(int slot) {
        // Only set stores entries, and it takes them as T.
        return slot >= 0 && slot < this.entries.length ? (T) this.entries[slot] : null;
    }

    /**
     * Sets the entry of a slot, replacing a previous one.
     *
     * @param slot  the slot
     * @param entry the entry
     * @throws IllegalArgumentException if the slot lies outside the table
     * @throws IllegalStateException    if the table is frozen
     */
    public void set(int slot, @NotNull T entry) {
        if (this.frozen) {
            throw Exceptions.newIllegalStateException("The slot table is frozen; the slot {0} cannot be set.", slot);
        }

        if (slot < 0 || slot >= this.entries.length) {
            throw Exceptions.newIllegalArgumentException("The slot {0} lies outside the {1} slots of the table.", slot, this.entries.length);
        }

        this.entries[slot] = entry;
    }

    /**
     * Ends the registration; later calls of {@link #set} fail. Freezing again has no effect.
     */
    public void freeze() {
        this.frozen = true;
    }
}
