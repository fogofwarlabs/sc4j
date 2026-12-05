package org.fogofwarlabs.sc4j.engine.content.economy;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * Holds an immutable amount per type of one kind, such as the capacity of each capacity kind a unit type provides. Types without an amount
 * have {@code 0}; the entries keep the order they were added in.
 *
 * @param <K> the identity type of the kind
 */
public final class TypeAmounts<K extends ContentType> {
    private static final @NotNull TypeAmounts<?> EMPTY = new TypeAmounts<>(List.of(), new int[0]);

    /**
     * Builds {@link TypeAmounts} instances.
     *
     * @param <K> the identity type of the kind
     */
    public static final class Builder<K extends ContentType> {
        private final @NotNull List<@NotNull K> types;
        private final @NotNull List<@NotNull Integer> amounts;

        /**
         * Creates a {@link Builder} instance without entries.
         */
        public Builder() {
            this.types   = new ArrayList<>();
            this.amounts = new ArrayList<>();
        }

        /**
         * Adds the amount of one type.
         *
         * @param type   the type
         * @param amount the amount
         * @return this instance for chaining
         * @throws IllegalArgumentException if the type already has an amount
         */
        public @NotNull Builder<K> add(@NotNull K type, int amount) {
            for (K added : this.types) {
                if (added == type) {
                    throw Exceptions.newIllegalArgumentException("The type {0} already has an amount.", type);
                }
            }

            this.types.add(type);
            this.amounts.add(amount);

            return this;
        }

        /**
         * Builds a {@link TypeAmounts} instance from the added entries.
         *
         * @return the built {@link TypeAmounts} instance
         */
        public @NotNull TypeAmounts<K> build() {
            int[] built = new int[this.amounts.size()];

            for (int index = 0; index < built.length; index++) {
                built[index] = this.amounts.get(index);
            }

            return new TypeAmounts<>(List.copyOf(this.types), built);
        }
    }

    /**
     * Returns the amounts without any entry.
     *
     * @param <K> the identity type of the kind
     * @return the empty amounts
     */
    @SuppressWarnings("unchecked")
    public static <K extends ContentType> @NotNull TypeAmounts<K> empty() {
        // The empty amounts hold no type of any kind.
        return (TypeAmounts<K>) EMPTY;
    }

    /**
     * Creates a {@link TypeAmounts} instance of one type.
     *
     * @param <K>    the identity type of the kind
     * @param type   the type
     * @param amount the amount
     * @return the created {@link TypeAmounts} instance
     */
    public static <K extends ContentType> @NotNull TypeAmounts<K> of(@NotNull K type, int amount) {
        return new Builder<K>().add(type, amount).build();
    }

    private final @NotNull List<@NotNull K> types;
    private final int @NotNull [] amounts;

    private TypeAmounts(@NotNull List<@NotNull K> types, int @NotNull [] amounts) {
        this.types   = types;
        this.amounts = amounts;
    }

    /**
     * @return the number of entries
     */
    public int getCount() {
        return this.amounts.length;
    }

    /**
     * Returns the type of one entry.
     *
     * @param index the entry index
     * @return the type
     * @throws IndexOutOfBoundsException if the index is outside the entries
     */
    public @NotNull K getType(int index) {
        return this.types.get(index);
    }

    /**
     * Returns the amount of one entry.
     *
     * @param index the entry index
     * @return the amount
     * @throws IndexOutOfBoundsException if the index is outside the entries
     */
    public int getAmount(int index) {
        return this.amounts[index];
    }

    /**
     * Returns the amount of a type.
     *
     * @param type the type
     * @return the amount, {@code 0} if the type has no entry
     */
    public int getAmount(@NotNull K type) {
        for (int index = 0; index < this.amounts.length; index++) {
            if (this.types.get(index) == type) {
                return this.amounts[index];
            }
        }

        return 0;
    }
}
