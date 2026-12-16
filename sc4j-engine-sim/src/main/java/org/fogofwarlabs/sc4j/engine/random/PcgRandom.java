package org.fogofwarlabs.sc4j.engine.random;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Generates random numbers with PCG32 (the XSH RR output of a {@code 64}-bit linear congruential state), the engine
 * default {@link DeterministicRandom}.
 * <p>
 * Each step advances the state as {@code state * 6364136223846793005 + increment} with {@code 64}-bit overflow and
 * returns {@code 32} output bits from the state before the step: {@code ((state >>> 18) ^ state) >>> 27}, truncated to
 * {@code 32} bits and rotated right by {@code state >>> 59}. {@link #next} returns the high {@code 31} of these bits;
 * {@link #nextRange} maps them as {@code minimum + ((next * (maximum - minimum + 1)) >>> 31)}, computed in {@code long}.
 * Seeding follows the PCG reference: the increment is {@code (stream << 1) | 1}, the state starts at {@code 0}, one step,
 * the seed is added and one more step follows.
 * <p>
 * A new generator is inactive, and a draw while inactive throws. The saved state holds the state and the increment.
 */
public final class PcgRandom implements DeterministicRandom {
    /**
     * The stream of {@link #factory()}: the default stream of the PCG reference (increment {@code 0x14057b7ef767814f}).
     */
    public static final long DEFAULT_STREAM = 0x14057b7ef767814fL >>> 1;

    /**
     * The {@code 64}-bit multiplier of the state step.
     */
    private static final long MULTIPLIER = 6364136223846793005L;
    /**
     * The number of bits of a value of {@link #next}.
     */
    private static final int OUTPUT_BITS = 31;
    /**
     * The right shift of the output XOR of the state.
     */
    private static final int XOR_SHIFT = 18;
    /**
     * The right shift that takes the output bits of the XORed state.
     */
    private static final int OUTPUT_SHIFT = 27;
    /**
     * The right shift that takes the rotation of the output from the state.
     */
    private static final int ROTATION_SHIFT = 59;

    /**
     * The positions of the saved words.
     */
    private static final int SAVED_STATE_LOW = 0;
    private static final int SAVED_STATE_HIGH = 1;
    private static final int SAVED_INCREMENT_LOW = 2;
    private static final int SAVED_INCREMENT_HIGH = 3;
    private static final int SAVED_LENGTH = 4;

    /**
     * The mask of the unsigned {@code 32}-bit value of an {@code int}.
     */
    private static final long UNSIGNED_INT_MASK = 0xFFFFFFFFL;

    /**
     * Creates a {@link RandomFactory} instance that creates generators of the {@link #DEFAULT_STREAM}.
     *
     * @return the created {@link RandomFactory} instance
     */
    public static @NotNull RandomFactory factory() {
        return seed -> new PcgRandom(seed, DEFAULT_STREAM);
    }

    private static long joinWords(int low, int high) {
        return (low & UNSIGNED_INT_MASK) | ((long) high << Integer.SIZE);
    }

    private long state;
    private long increment;

    private boolean active;

    /**
     * Creates a {@link PcgRandom} instance, inactive.
     *
     * @param seed   the seed
     * @param stream the stream; generators with different streams give different sequences for the same seed
     */
    public PcgRandom(long seed, long stream) {
        this.state     = 0L;
        this.increment = (stream << 1) | 1L;

        this.active = false;

        this.step();
        this.state += seed;
        this.step();
    }

    /**
     * @return the number of bits of a value of {@link #next}: its values are {@code 0} up to {@code (1 << getOutputBits()) - 1}
     */
    @Override
    public int getOutputBits() {
        return OUTPUT_BITS;
    }

    /**
     * @return {@code true} if the generator draws, {@code false} otherwise
     */
    @Override
    public boolean isActive() {
        return this.active;
    }

    /**
     * Sets whether the generator draws.
     *
     * @param active whether the generator draws
     * @return the previous value
     */
    @Override
    public boolean setActive(boolean active) {
        boolean previous = this.active;

        this.active = active;

        return previous;
    }


    /**
     * Draws the next value.
     *
     * @return the drawn value, {@code 0} up to {@code (1 << getOutputBits()) - 1}
     * @throws IllegalStateException if the generator is inactive
     */
    @Override
    public int next() {
        if (!this.active) {
            throw Exceptions.newIllegalStateException("A random value is drawn outside a tick.");
        }

        return this.step() >>> (Integer.SIZE - OUTPUT_BITS);
    }

    /**
     * Draws the next value of an inclusive range. One call draws exactly one value of {@link #next}.
     *
     * @param minimum the lowest value
     * @param maximum the highest value, at least {@code minimum}
     * @return the drawn value, {@code minimum} up to {@code maximum}
     * @throws IllegalArgumentException if the maximum is lower than the minimum
     * @throws IllegalStateException    if the generator is inactive
     */
    @Override
    public int nextRange(int minimum, int maximum) {
        if (maximum < minimum) {
            throw Exceptions.newIllegalArgumentException("The random range {0}..{1} is empty.", minimum, maximum);
        }

        long span = (long) maximum - minimum + 1L;

        return (int) (minimum + ((this.next() * span) >>> OUTPUT_BITS));
    }

    /**
     * Saves the generator state, without the active flag: the state and the increment.
     *
     * @return the saved state
     */
    @Override
    public @NotNull RandomState saveState() {
        int[] words = new int[SAVED_LENGTH];

        words[SAVED_STATE_LOW]      = (int) this.state;
        words[SAVED_STATE_HIGH]     = (int) (this.state >>> Integer.SIZE);
        words[SAVED_INCREMENT_LOW]  = (int) this.increment;
        words[SAVED_INCREMENT_HIGH] = (int) (this.increment >>> Integer.SIZE);

        return RandomState.of(words);
    }

    /**
     * Restores a state saved by a generator of the same implementation; the active flag stays as it is.
     *
     * @param state the saved state
     * @throws IllegalArgumentException if the state was not saved by a PCG generator
     */
    @Override
    public void restoreState(@NotNull RandomState state) {
        if (state.getWordCount() != SAVED_LENGTH || (state.getWord(SAVED_INCREMENT_LOW) & 1) == 0) {
            throw Exceptions.newIllegalArgumentException("The random state was not saved by a PCG generator: {0}", state);
        }

        this.state     = joinWords(state.getWord(SAVED_STATE_LOW), state.getWord(SAVED_STATE_HIGH));
        this.increment = joinWords(state.getWord(SAVED_INCREMENT_LOW), state.getWord(SAVED_INCREMENT_HIGH));
    }

    /**
     * Tests whether this part can write its state concurrently with the other parts of its game that answer {@code true}
     * ({@link org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer#capture}). Such a part's {@link #writeSnapshot} only reads, or changes
     * only state that no other part's {@link #writeSnapshot}, {@link org.fogofwarlabs.sc4j.engine.state.StateHashContributor#contributeStateHash} or
     * getter reads, and writes the same values on any thread. It never runs while the game runs a tick or while the same part writes its state for
     * another capture. A part made of other contributors answers for them too
     * ({@link org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor#isConcurrentCaptureReady}). A part that answers {@code false} is
     * written alone, after every part before it and before every part after it, as a single writer writes it.
     * <p>
     * Writing reads only this part's own state.
     *
     * @return {@code true}
     */
    @Override
    public boolean canCaptureConcurrently() {
        return true;
    }

    /**
     * Writes this part of the simulation state: the words of {@link #saveState()}.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        writer.writeInt(SAVED_LENGTH);
        writer.writeInt((int) this.state);
        writer.writeInt((int) (this.state >>> Integer.SIZE));
        writer.writeInt((int) this.increment);
        writer.writeInt((int) (this.increment >>> Integer.SIZE));
    }

    /**
     * Reads this part of the simulation state back, replacing the current values: the saved words. The active flag stays as it is.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early or the words are no state of a PCG generator
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        reader.readLength(SAVED_LENGTH);

        long readState = joinWords(reader.readInt(), reader.readInt());
        int incrementLow = reader.readInt();
        int incrementHigh = reader.readInt();

        if ((incrementLow & 1) == 0) {
            throw Exceptions.newIOException("The state snapshot holds no random state of a PCG generator.");
        }

        this.state     = readState;
        this.increment = joinWords(incrementLow, incrementHigh);
    }

    /**
     * Mixes this part of the simulation state into the hash: the state and the increment.
     *
     * @param hash  the hash being computed
     * @param scope the scope of the pass, {@link StateScope#SHARED} for the shared state hash or {@link StateScope#MACHINE} for the full one
     */
    @Override
    public void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope) {
        hash.mixLong(this.state);
        hash.mixLong(this.increment);
    }

    /**
     * Advances the state once.
     *
     * @return the {@code 32} output bits of the state before the step
     */
    private int step() {
        long previous = this.state;

        this.state = previous * MULTIPLIER + this.increment;

        int output = (int) (((previous >>> XOR_SHIFT) ^ previous) >>> OUTPUT_SHIFT);

        return Integer.rotateRight(output, (int) (previous >>> ROTATION_SHIFT));
    }
}
