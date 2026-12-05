package org.fogofwarlabs.sc4j.engine.pool;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Holds the values of the pool capacities of a game ({@link PoolCapacityKey}), in the order they were first set. A pool capacity that is not set
 * is {@code 0}. Instances are immutable.
 */
public final class PoolCapacities {
    /**
     * The pool capacities that set nothing: every pool capacity is {@code 0}.
     */
    public static final @NotNull PoolCapacities EMPTY = new Builder().build();

    /**
     * Builds {@link PoolCapacities} instances.
     */
    public static final class Builder {
        private final @NotNull List<@NotNull PoolCapacityKey> keys;
        private final @NotNull List<@NotNull Integer> values;

        /**
         * Creates a {@link Builder} instance that sets nothing.
         */
        public Builder() {
            this.keys   = new ArrayList<>();
            this.values = new ArrayList<>();
        }

        /**
         * Creates a {@link Builder} instance with the values of other pool capacities.
         *
         * @param base the pool capacities to start from
         */
        public Builder(@NotNull PoolCapacities base) {
            this();

            this.setAll(base);
        }

        /**
         * Sets the value of a pool capacity; a key set again keeps its position.
         *
         * @param key   the key
         * @param value the value, {@code 0} up to the key's maximum
         * @return this instance for chaining
         * @throws IllegalArgumentException if the value is out of the key's range
         */
        public @NotNull Builder set(@NotNull PoolCapacityKey key, int value) {
            key.checkValue(value);

            int index = this.keys.indexOf(key);

            if (index < 0) {
                this.keys.add(key);
                this.values.add(value);
            } else {
                this.values.set(index, value);
            }

            return this;
        }

        /**
         * Sets every value of other pool capacities, in their order.
         *
         * @param poolCapacities the pool capacities
         * @return this instance for chaining
         */
        public @NotNull Builder setAll(@NotNull PoolCapacities poolCapacities) {
            for (int index = 0; index < poolCapacities.getCount(); index++) {
                this.set(poolCapacities.getKey(index), poolCapacities.getValue(index));
            }

            return this;
        }

        /**
         * Builds a {@link PoolCapacities} instance.
         *
         * @return the built {@link PoolCapacities} instance
         */
        public @NotNull PoolCapacities build() {
            int[] builtValues = new int[this.values.size()];

            for (int index = 0; index < builtValues.length; index++) {
                builtValues[index] = this.values.get(index);
            }

            return new PoolCapacities(this.keys.toArray(new PoolCapacityKey[0]), builtValues);
        }
    }

    private final @NotNull PoolCapacityKey @NotNull [] keys;
    private final int @NotNull [] values;

    private PoolCapacities(@NotNull PoolCapacityKey @NotNull [] keys, int @NotNull [] values) {
        this.keys   = keys;
        this.values = values;
    }

    /**
     * @return the number of set pool capacities
     */
    public int getCount() {
        return this.keys.length;
    }

    /**
     * Returns the key of one set pool capacity.
     *
     * @param index the position in the order the pool capacities were first set
     * @return the key
     */
    public @NotNull PoolCapacityKey getKey(int index) {
        return this.keys[index];
    }

    /**
     * Returns the value of one set pool capacity.
     *
     * @param index the position in the order the pool capacities were first set
     * @return the value
     */
    public int getValue(int index) {
        return this.values[index];
    }

    /**
     * Returns the value of a pool capacity.
     *
     * @param key the key
     * @return the value, {@code 0} if it is not set
     */
    public int get(@NotNull PoolCapacityKey key) {
        for (int index = 0; index < this.keys.length; index++) {
            if (this.keys[index] == key) {
                return this.values[index];
            }
        }

        return 0;
    }

    /**
     * Checks whether a pool capacity is set.
     *
     * @param key the key
     * @return {@code true} if the pool capacity is set, {@code false} otherwise
     */
    public boolean contains(@NotNull PoolCapacityKey key) {
        for (PoolCapacityKey set : this.keys) {
            if (set == key) {
                return true;
            }
        }

        return false;
    }


    /**
     * Returns these pool capacities with the values of other pool capacities replacing theirs.
     *
     * @param overrides the pool capacities whose values replace these
     * @return the combined pool capacities, or this instance if the overrides set nothing
     */
    public @NotNull PoolCapacities with(@NotNull PoolCapacities overrides) {
        return overrides.getCount() == 0 ? this : new Builder(this).setAll(overrides).build();
    }

    /**
     * @param other the object to compare with
     * @return {@code true} if the other object sets the same keys to the same values in the same order, {@code false} otherwise
     */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof PoolCapacities poolCapacities && Arrays.equals(this.keys, poolCapacities.keys) &&
               Arrays.equals(this.values, poolCapacities.values);
    }

    /**
     * @return a hash of the values
     */
    @Override
    public int hashCode() {
        return Arrays.hashCode(this.values);
    }

    /**
     * @return the keys and values, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        StringBuilder text = new StringBuilder("{");

        for (int index = 0; index < this.keys.length; index++) {
            text.append(index > 0 ? ", " : "").append(this.keys[index].getName()).append('=').append(this.values[index]);
        }

        return text.append('}').toString();
    }
}
