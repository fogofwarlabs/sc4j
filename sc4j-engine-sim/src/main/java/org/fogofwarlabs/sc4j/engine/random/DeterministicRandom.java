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
 *     <li>The sequence depends only on the seed the generator was created with and on the draws made since; never on a
 *     clock, the platform or an identity hash code. Implementations use integer arithmetic only.</li>
 *     <li>The generator draws only while it is active. The tick runner activates it for each tick and deactivates it
 *     afterwards; code that draws outside a tick opens its own active range with {@link #setActive} and restores the
 *     previous value. What a draw outside an active range does is the implementation's rule; the engine default
 *     {@link PcgRandom} refuses it.</li>
 *     <li>The active flag belongs to the runner, not to the game state: {@link #saveState}, the state hash and the state
 *     snapshot leave it out, and {@link #restoreState} keeps it.</li>
 *     <li>{@link #restoreState} of a {@link #saveState} result makes every later draw equal to what it was when the state
 *     was saved.</li>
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
