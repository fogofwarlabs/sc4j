package org.fogofwarlabs.sc4j.engine.random;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Generates the random numbers of one game.
 * <p>
 * Determinism contract:
 * <ul>
 *     <li>The sequence depends only on the seed and the draws made since; never on a clock, the platform or an identity hash code.
 *     Implementations use integer arithmetic only.</li>
 *     <li>The generator draws only while it is active. The tick runner activates it for each tick; code that draws outside a tick sets it
 *     active with {@link #setActive} and restores the previous value. A draw while inactive is implementation-defined; {@link PcgRandom}
 *     throws.</li>
 *     <li>{@link #saveState}, the state hash and the state snapshot leave the active flag out, and {@link #restoreState} keeps it.</li>
 *     <li>{@link #restoreState} of a {@link #saveState} result repeats every later draw of the saved state.</li>
 * </ul>
 */
public interface DeterministicRandom extends StateHashContributor, SnapshotContributor {
    /**
     * @return the number of bits of a value of {@link #next}: its values are {@code 0} up to {@code (1 << getOutputBits()) - 1}
     */
    int getOutputBits();

    /**
     * @return {@code true} if the generator draws, {@code false} otherwise
     */
    boolean isActive();

    /**
     * Sets whether the generator draws.
     *
     * @param active whether the generator draws
     * @return the previous value
     */
    boolean setActive(boolean active);


    /**
     * Draws the next value.
     *
     * @return the drawn value, {@code 0} up to {@code (1 << getOutputBits()) - 1}
     */
    int next();

    /**
     * Draws the next value of an inclusive range. One call draws exactly one value of {@link #next}.
     *
     * @param minimum the lowest value
     * @param maximum the highest value, at least {@code minimum}
     * @return the drawn value, {@code minimum} up to {@code maximum}
     */
    int nextRange(int minimum, int maximum);

    /**
     * Draws random bits: the high bits of as many values of {@link #next} as the count needs, the first value in the highest bits. A value whose
     * bits are only used in part gives its highest ones.
     *
     * @param count the number of bits, {@code 1} up to {@link Long#SIZE}
     * @return the drawn bits, as the low {@code count} bits of the value
     * @throws IllegalArgumentException if the count is out of its range
     */
    default long nextBits(int count) {
        if (count < 1 || count > Long.SIZE) {
            throw Exceptions.newIllegalArgumentException("Invalid number of random bits: {0}", count);
        }

        int outputBits = this.getOutputBits();
        long bits = 0L;

        for (int collected = 0; collected < count; collected += outputBits) {
            int taken = Math.min(outputBits, count - collected);

            bits = bits << taken | Integer.toUnsignedLong(this.next()) >>> outputBits - taken;
        }

        return bits;
    }

    /**
     * Saves the generator state, without the active flag.
     *
     * @return the saved state
     */
    @NotNull RandomState saveState();

    /**
     * Restores a state saved by a generator of the same implementation; the active flag stays as it is.
     *
     * @param state the saved state
     * @throws IllegalArgumentException if the state was not saved by a generator of this implementation
     */
    void restoreState(@NotNull RandomState state);

    /**
     * Writes this part of the simulation state: the words of {@link #saveState()}.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    default void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        writer.writeInts(this.saveState().toArray());
    }

    /**
     * Reads this part of the simulation state back, replacing the current values: the saved words, restored with {@link #restoreState}.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early or the words are no state of this implementation
     */
    @Override
    default void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        RandomState state = RandomState.of(reader.readIntArray());

        try {
            this.restoreState(state);
        } catch (IllegalArgumentException exception) {
            throw Exceptions.newIOException(exception, "The state snapshot holds no random state of this generator.");
        }
    }
}
