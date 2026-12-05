package org.fogofwarlabs.sc4j.manifest.settings;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * Holds two integers, the value of a {@link PairSetting}: for example the width and the height of a size or the x and the y of a position.
 */
public final class IntegerPair {
    private final int first;
    private final int second;

    /**
     * Creates an {@link IntegerPair} instance.
     *
     * @param first  the first integer, such as a width or an x
     * @param second the second integer, such as a height or a y
     */
    public IntegerPair(int first, int second) {
        this.first  = first;
        this.second = second;
    }

    /**
     * @return the first integer, such as a width or an x
     */
    public int getFirst() {
        return this.first;
    }

    /**
     * @return the second integer, such as a height or a y
     */
    public int getSecond() {
        return this.second;
    }


    /**
     * Indicates whether some other object is "equal to" this one.
     *
     * @param other the reference object with which to compare
     * @return {@code true} if this object is the same as the other argument, {@code false} otherwise
     * @implSpec Two pairs are equal when both integers are equal.
     */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof IntegerPair pair && pair.first == this.first && pair.second == this.second;
    }

    /**
     * Returns a hash code value for the object.
     *
     * @return a hash code value for this object
     * @implSpec Combines the two integers, consistent with {@link #equals(Object)}.
     */
    @Override
    public int hashCode() {
        return Objects.hash(this.first, this.second);
    }

    /**
     * {@return a string representation of the object}
     *
     * @implSpec Returns the two integers in parentheses, such as {@code (640, 480)}.
     */
    @Override
    public @NotNull String toString() {
        return "(" + this.first + ", " + this.second + ")";
    }
}
