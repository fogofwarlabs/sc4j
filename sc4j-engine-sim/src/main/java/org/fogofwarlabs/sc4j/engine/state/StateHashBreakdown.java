package org.fogofwarlabs.sc4j.engine.state;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Holds a state hash with the hash of each of its parts, taken at the same state.
 * <p>
 * Each part hash is the hash of one contributor's values alone, from {@link StateHash#OFFSET_BASIS}. The part hashes name the parts that differ
 * between two machines at the same tick ({@link #findDifferentParts}); the state hash is not computed from them. The breakdown is immutable.
 */
public final class StateHashBreakdown {
    /**
     * One part of a breakdown: its name and the hash of its values alone. The part is immutable.
     */
    public static final class Part {
        private final @NotNull String name;
        private final long hash;

        /**
         * Creates a {@link Part} instance.
         *
         * @param name the name of the part
         * @param hash the hash of the part's values alone
         */
        public Part(@NotNull String name, long hash) {
            this.name = name;
            this.hash = hash;
        }

        /**
         * @return the name of the part
         */
        public @NotNull String getName() {
            return this.name;
        }

        /**
         * @return the hash of the part's values alone
         */
        public long getHash() {
            return this.hash;
        }

        /**
         * @param object the other object
         * @return {@code true} if the other object is a part of the same name and hash, {@code false} otherwise
         */
        @Override
        public boolean equals(@Nullable Object object) {
            return object instanceof Part other && other.name.equals(this.name) && other.hash == this.hash;
        }

        /**
         * @return the hash code of the name and the hash
         */
        @Override
        public int hashCode() {
            return 31 * this.name.hashCode() + Long.hashCode(this.hash);
        }

        /**
         * @return the name and the hash of the part, for diagnostics
         */
        @Override
        public @NotNull String toString() {
            return String.format("%s %016x", this.name, this.hash);
        }
    }

    private final long stateHash;

    private final @NotNull List<@NotNull Part> parts;

    /**
     * Creates a {@link StateHashBreakdown} instance.
     *
     * @param stateHash the state hash of all parts
     * @param parts     the parts in contribution order
     */
    public StateHashBreakdown(long stateHash, @NotNull List<@NotNull Part> parts) {
        this.stateHash = stateHash;

        this.parts = List.copyOf(parts);
    }

    /**
     * @return the state hash of all parts
     */
    public long getStateHash() {
        return this.stateHash;
    }

    /**
     * @return the parts in contribution order
     */
    public @NotNull List<@NotNull Part> getParts() {
        return this.parts;
    }

    /**
     * Lists the names of the parts.
     *
     * @return the created list of the names of the parts in contribution order
     */
    public @NotNull List<@NotNull String> getNames() {
        return this.parts.stream().map(Part::getName).toList();
    }

    /**
     * Finds the parts that differ from another breakdown, by name: a part of this breakdown that the other one holds with another hash or does
     * not hold, in contribution order, then a part only the other one holds, in its contribution order. A name held more than once compares its
     * parts in their order, each with the part of the same name and place in that order on the other side.
     *
     * @param other the other breakdown, such as of another machine at the same tick
     * @return the names of the parts that differ, empty if every part matches
     */
    public @NotNull List<@NotNull String> findDifferentParts(@NotNull StateHashBreakdown other) {
        Map<String, List<Part>> ownParts = groupPartsByName(this.parts);
        Map<String, List<Part>> otherParts = groupPartsByName(other.parts);
        Map<String, Integer> occurrences = new HashMap<>();
        List<String> different = new ArrayList<>();

        for (Part part : this.parts) {
            int occurrence = occurrences.merge(part.getName(), 1, Integer::sum) - 1;
            List<Part> named = otherParts.getOrDefault(part.getName(), List.of());

            if (occurrence >= named.size() || named.get(occurrence).getHash() != part.getHash()) {
                different.add(part.getName());
            }
        }

        occurrences.clear();

        for (Part part : other.parts) {
            int occurrence = occurrences.merge(part.getName(), 1, Integer::sum) - 1;

            if (occurrence >= ownParts.getOrDefault(part.getName(), List.of()).size()) {
                different.add(part.getName());
            }
        }

        return different;
    }

    private static @NotNull Map<@NotNull String, @NotNull List<@NotNull Part>> groupPartsByName(@NotNull List<@NotNull Part> parts) {
        Map<String, List<Part>> grouped = new HashMap<>();

        for (Part part : parts) {
            grouped.computeIfAbsent(part.getName(), name -> new ArrayList<>()).add(part);
        }

        return grouped;
    }
}
