package org.fogofwarlabs.sc4j.engine.state;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Collects the named parts of a state hash breakdown under construction ({@link StateHashBreakdown}), each hashed alone from
 * {@link StateHash#OFFSET_BASIS} in the pass of one scope ({@link #getScope()}).
 * <p>
 * The parts a {@link StateHashPartContributor} adds ({@link #addParts}) are named after the part that holds them, a space and their own name.
 * The collection is not thread-safe.
 */
public final class StateHashParts {
    private final @NotNull StateHash hash;
    private final @NotNull StateScope scope;

    private final @NotNull List<@NotNull String> names;
    private long @NotNull [] hashes;

    private @NotNull String prefix;

    /**
     * Creates an empty {@link StateHashParts} instance.
     *
     * @param capacity the number of parts expected, at least {@code 0}
     * @param scope    the scope of the pass each part is hashed in, {@link StateScope#SHARED} or {@link StateScope#MACHINE}
     * @throws IllegalArgumentException if the scope is {@link StateScope#LOCAL}
     */
    @ApiStatus.Internal
    public StateHashParts(int capacity, @NotNull StateScope scope) {
        if (scope == StateScope.LOCAL) {
            throw Exceptions.newIllegalArgumentException("A state hash breakdown has no {0} pass.", scope);
        }

        this.hash  = new StateHash();
        this.scope = scope;

        this.names  = new ArrayList<>(capacity);
        this.hashes = new long[capacity];

        this.prefix = "";
    }

    /**
     * @return the scope of the pass each part is hashed in, {@link StateScope#SHARED} for the shared state hash or {@link StateScope#MACHINE} for the full one
     */
    public @NotNull StateScope getScope() {
        return this.scope;
    }

    /**
     * @return the number of parts added
     */
    public int getCount() {
        return this.names.size();
    }


    /**
     * Hashes one part of the state alone, as the pass of the scope of the breakdown holds it ({@link #getScope()}), and adds it under a name.
     *
     * @param name the name of the part, after the name of the part that holds it
     * @param part the contributor of the part's values
     */
    public void add(@NotNull String name, @NotNull StateHashContributor part) {
        StateHash hash = this.hash.reset();

        part.contributeStateHash(hash, this.scope);

        this.add(name, hash.getValue());
    }

    /**
     * Adds one part of the state whose hash alone, from {@link StateHash#OFFSET_BASIS}, is known already, such as a kept digest.
     *
     * @param name the name of the part, after the name of the part that holds it
     * @param hash the hash of the part alone
     */
    public void add(@NotNull String name, long hash) {
        int count = this.names.size();

        if (count == this.hashes.length) {
            this.hashes = Arrays.copyOf(this.hashes, Math.max(1, count * 2));
        }

        this.hashes[count] = hash;
        this.names.add(this.prefix + name);
    }

    /**
     * Adds the named parts of a contributor ({@link StateHashPartContributor#contributeStateHashParts}), each named after {@code name}, a space
     * and the part's own name.
     *
     * @param name        the name of the part that holds the parts
     * @param contributor the contributor of the parts
     */
    public void addParts(@NotNull String name, @NotNull StateHashPartContributor contributor) {
        String outer = this.prefix;

        this.prefix = outer + name + " ";

        try {
            contributor.contributeStateHashParts(this);
        } finally {
            this.prefix = outer;
        }
    }

    /**
     * Creates a {@link StateHashBreakdown} instance of the added parts.
     *
     * @param stateHash the state hash of all parts
     * @return the created {@link StateHashBreakdown} instance
     */
    @ApiStatus.Internal
    public @NotNull StateHashBreakdown createBreakdown(long stateHash) {
        List<StateHashBreakdown.Part> parts = new ArrayList<>(this.names.size());

        for (int index = 0; index < this.names.size(); index++) {
            parts.add(new StateHashBreakdown.Part(this.names.get(index), this.hashes[index]));
        }

        return new StateHashBreakdown(stateHash, parts);
    }
}
