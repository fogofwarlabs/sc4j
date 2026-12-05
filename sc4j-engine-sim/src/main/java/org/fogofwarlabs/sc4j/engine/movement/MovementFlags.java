package org.fogofwarlabs.sc4j.engine.movement;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds a set of movement flags ({@link MovementFlag}) as an immutable value. Every set exists once, so the operations return shared instances
 * and allocate nothing; sets compare by identity as well as by value. The motion state stores the bits of a set ({@link #getBits()}).
 */
public final class MovementFlags {
    /**
     * The number of sets: one per combination of the flags.
     */
    private static final int SET_COUNT = 1 << MovementFlag.values().length;
    /**
     * Every set, by its bits; initialized before the sets below that read it.
     */
    private static final @NotNull MovementFlags @NotNull [] SETS = createSets();

    /**
     * The empty set.
     */
    public static final @NotNull MovementFlags NONE = SETS[0];

    /**
     * Returns the set of some bits.
     *
     * @param bits the bits of the flags ({@link MovementFlag#getMask()})
     * @return the set
     * @throws IllegalArgumentException if a bit names no flag
     */
    public static @NotNull MovementFlags of(int bits) {
        if (bits < 0 || bits >= SET_COUNT) {
            throw Exceptions.newIllegalArgumentException("Invalid movement flag bits: {0}", bits);
        }

        return SETS[bits];
    }

    /**
     * Returns the set of one flag.
     *
     * @param flag the flag
     * @return the set
     */
    public static @NotNull MovementFlags of(@NotNull MovementFlag flag) {
        return SETS[flag.getMask()];
    }

    private static @NotNull MovementFlags @NotNull [] createSets() {
        MovementFlags[] sets = new MovementFlags[SET_COUNT];

        for (int bits = 0; bits < SET_COUNT; bits++) {
            sets[bits] = new MovementFlags(bits);
        }

        return sets;
    }

    private final int bits;

    private MovementFlags(int bits) {
        this.bits = bits;
    }

    /**
     * @return the bits of the flags of the set ({@link MovementFlag#getMask()})
     */
    public int getBits() {
        return this.bits;
    }

    /**
     * Checks whether the set holds a flag.
     *
     * @param flag the flag
     * @return {@code true} if the set holds the flag, {@code false} otherwise
     */
    public boolean contains(@NotNull MovementFlag flag) {
        return (this.bits & flag.getMask()) != 0;
    }

    /**
     * @return {@code true} if the set holds no flag, {@code false} otherwise
     */
    public boolean isEmpty() {
        return this.bits == 0;
    }


    /**
     * Returns the set with a flag added.
     *
     * @param flag the flag
     * @return the set with the flag
     */
    public @NotNull MovementFlags with(@NotNull MovementFlag flag) {
        return SETS[this.bits | flag.getMask()];
    }

    /**
     * Returns the set with a flag added or removed.
     *
     * @param flag    the flag
     * @param present whether the returned set holds the flag
     * @return the set with or without the flag
     */
    public @NotNull MovementFlags with(@NotNull MovementFlag flag, boolean present) {
        return present ? this.with(flag) : this.without(flag);
    }

    /**
     * Returns the set without a flag.
     *
     * @param flag the flag
     * @return the set without the flag
     */
    public @NotNull MovementFlags without(@NotNull MovementFlag flag) {
        return SETS[this.bits & ~flag.getMask()];
    }

    /**
     * @param other the object to compare with
     * @return {@code true} if the other object is a set of the same flags, {@code false} otherwise
     */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof MovementFlags flags && this.bits == flags.bits;
    }

    /**
     * @return the bits of the set
     */
    @Override
    public int hashCode() {
        return this.bits;
    }

    /**
     * @return the names of the flags of the set, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        StringBuilder text = new StringBuilder("[");

        for (MovementFlag flag : MovementFlag.values()) {
            if (this.contains(flag)) {
                text.append(text.length() > 1 ? ", " : "").append(flag);
            }
        }

        return text.append(']').toString();
    }
}
