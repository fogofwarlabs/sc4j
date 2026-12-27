package org.fogofwarlabs.sc4j.engine.state;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * Accumulates the {@code 64}-bit state hash.
 * <p>
 * The hash starts at {@link #OFFSET_BASIS}. Each mixed {@code int} is taken as an unsigned {@code 32}-bit value: the hash is XORed with it,
 * multiplied by {@link #PRIME} and then XORed with itself shifted right by {@link #FOLD_SHIFT} bits. A {@code long} is mixed as its low and
 * then its high {@code 32} bits, a {@code boolean} as {@code 1} or {@code 0}, a {@code float} as its raw IEEE 754 bits
 * ({@link Float#floatToRawIntBits}), so every NaN payload and both zeros keep their own value. The function does not change within one major
 * engine version.
 * <p>
 * A range of a primitive array is mixed as a whole ({@link #mixInts}, {@link #mixLongs}, {@link #mixFloats}, {@link #mixBooleans},
 * {@link #mixBytes}): the values are folded in {@link #LANE_COUNT} independent lanes, each lane starting at {@link #OFFSET_BASIS} and taking
 * the values whose position in the range has its lane number as the remainder modulo {@link #LANE_COUNT}, with the step of {@link #mix}; then
 * the number of values and each lane as a {@code long}, in lane order, are mixed into the hash. The lane hashes ({@link #startLanes()}) fold
 * the values of a sequence of parts the same way, one part per lane in turn.
 * <p>
 * Alongside the hash, an instance keeps a part hash: the same function over the values mixed since the last {@link #startPart()}, so one pass
 * also gives the hash of each part of the mixed values on its own.
 * <p>
 * An instance is reused across computations through {@link #reset()}.
 */
public final class StateHash {
    /**
     * The initial value of the hash (the {@code 64}-bit FNV offset basis).
     */
    public static final long OFFSET_BASIS = 0xcbf29ce484222325L;
    /**
     * The multiplier of each mix step (the {@code 64}-bit FNV prime).
     */
    public static final long PRIME = 0x100000001b3L;
    /**
     * The right shift folded into the hash after each mixed value.
     */
    public static final int FOLD_SHIFT = 29;
    /**
     * The number of independent lanes a range of values is folded in.
     */
    public static final int LANE_COUNT = 4;

    /**
     * The mask of the unsigned {@code 32}-bit value of an {@code int}.
     */
    private static final long UNSIGNED_INT_MASK = 0xFFFFFFFFL;
    /**
     * The mask of the lane number of a position.
     */
    private static final int LANE_MASK = LANE_COUNT - 1;

    /**
     * Returns a lane hash after one more {@code int} value: the step of {@link #mix}.
     */
    private static long step(long lane, int mixed) {
        long hash = (lane ^ (mixed & UNSIGNED_INT_MASK)) * PRIME;

        return hash ^ hash >>> FOLD_SHIFT;
    }

    private long value;
    private long partValue;

    private @NotNull StateHash @Nullable [] lanes;
    private boolean lanesStarted;

    /**
     * Creates a {@link StateHash} instance at {@link #OFFSET_BASIS}, its part hash too.
     */
    public StateHash() {
        this.value     = OFFSET_BASIS;
        this.partValue = OFFSET_BASIS;

        this.lanes        = null;
        this.lanesStarted = false;
    }

    /**
     * @return the hash of the values mixed since the last {@link #reset()}
     */
    public long getValue() {
        return this.value;
    }

    /**
     * @return the part hash: the hash of the values mixed since the last {@link #startPart()} or {@link #reset()}
     */
    public long getPartValue() {
        return this.partValue;
    }

    /**
     * Returns the lane hash of a position of the sequence of parts started with {@link #startLanes()}: the lane of the position's remainder
     * modulo {@link #LANE_COUNT}.
     *
     * @param position the position of the part in the sequence, {@code 0} or more
     * @return the lane hash
     * @throws IllegalStateException if no lanes are started
     */
    public @NotNull StateHash getLane(int position) {
        return this.requireStartedLanes()[position & LANE_MASK];
    }


    /**
     * Mixes an {@code int} value as an unsigned {@code 32}-bit value.
     *
     * @param mixed the value
     * @return this instance for chaining
     */
    public @NotNull StateHash mix(int mixed) {
        long unsigned = mixed & UNSIGNED_INT_MASK;
        long hash = (this.value ^ unsigned) * PRIME;
        long part = (this.partValue ^ unsigned) * PRIME;

        this.value     = hash ^ hash >>> FOLD_SHIFT;
        this.partValue = part ^ part >>> FOLD_SHIFT;

        return this;
    }

    /**
     * Mixes a {@code long} value: its low and then its high {@code 32} bits.
     *
     * @param mixed the value
     * @return this instance for chaining
     */
    public @NotNull StateHash mixLong(long mixed) {
        this.mix((int) mixed);

        return this.mix((int) (mixed >>> Integer.SIZE));
    }

    /**
     * Mixes a {@code boolean} value as {@code 1} or {@code 0}.
     *
     * @param mixed the value
     * @return this instance for chaining
     */
    public @NotNull StateHash mixBoolean(boolean mixed) {
        return this.mix(mixed ? 1 : 0);
    }

    /**
     * Mixes a {@code float} value as its raw IEEE 754 bits.
     *
     * @param mixed the value
     * @return this instance for chaining
     */
    public @NotNull StateHash mixFloat(float mixed) {
        return this.mix(Float.floatToRawIntBits(mixed));
    }

    /**
     * Mixes every value of an {@code int} array in index order, after its length.
     *
     * @param mixed the values
     * @return this instance for chaining
     */
    public @NotNull StateHash mixArray(int @NotNull [] mixed) {
        this.mix(mixed.length);

        for (int value : mixed) {
            this.mix(value);
        }

        return this;
    }

    /**
     * Mixes a range of an {@code int} array as a whole: the values folded in lanes, then their number and the lanes.
     *
     * @param mixed the values
     * @param start the index of the first value
     * @param end   the index after the last value
     * @return this instance for chaining
     * @throws IndexOutOfBoundsException if the range is outside the array
     */
    public @NotNull StateHash mixInts(int @NotNull [] mixed, int start, int end) {
        Objects.checkFromToIndex(start, end, mixed.length);

        long lane0 = OFFSET_BASIS;
        long lane1 = OFFSET_BASIS;
        long lane2 = OFFSET_BASIS;
        long lane3 = OFFSET_BASIS;
        int index = start;

        for (; index <= end - LANE_COUNT; index += LANE_COUNT) {
            lane0 = step(lane0, mixed[index]);
            lane1 = step(lane1, mixed[index + 1]);
            lane2 = step(lane2, mixed[index + 2]);
            lane3 = step(lane3, mixed[index + 3]);
        }

        if (index < end) {
            lane0 = step(lane0, mixed[index]);
        }

        if (index + 1 < end) {
            lane1 = step(lane1, mixed[index + 1]);
        }

        if (index + 2 < end) {
            lane2 = step(lane2, mixed[index + 2]);
        }

        return this.mixLanes(end - start, lane0, lane1, lane2, lane3);
    }

    /**
     * Mixes a range of a {@code long} array as a whole: the values folded in lanes, each value as its low and then its high {@code 32} bits,
     * then their number and the lanes.
     *
     * @param mixed the values
     * @param start the index of the first value
     * @param end   the index after the last value
     * @return this instance for chaining
     * @throws IndexOutOfBoundsException if the range is outside the array
     */
    public @NotNull StateHash mixLongs(long @NotNull [] mixed, int start, int end) {
        Objects.checkFromToIndex(start, end, mixed.length);

        long lane0 = OFFSET_BASIS;
        long lane1 = OFFSET_BASIS;
        long lane2 = OFFSET_BASIS;
        long lane3 = OFFSET_BASIS;
        int index = start;

        for (; index <= end - LANE_COUNT; index += LANE_COUNT) {
            lane0 = step(step(lane0, (int) mixed[index]), (int) (mixed[index] >>> Integer.SIZE));
            lane1 = step(step(lane1, (int) mixed[index + 1]), (int) (mixed[index + 1] >>> Integer.SIZE));
            lane2 = step(step(lane2, (int) mixed[index + 2]), (int) (mixed[index + 2] >>> Integer.SIZE));
            lane3 = step(step(lane3, (int) mixed[index + 3]), (int) (mixed[index + 3] >>> Integer.SIZE));
        }

        if (index < end) {
            lane0 = step(step(lane0, (int) mixed[index]), (int) (mixed[index] >>> Integer.SIZE));
        }

        if (index + 1 < end) {
            lane1 = step(step(lane1, (int) mixed[index + 1]), (int) (mixed[index + 1] >>> Integer.SIZE));
        }

        if (index + 2 < end) {
            lane2 = step(step(lane2, (int) mixed[index + 2]), (int) (mixed[index + 2] >>> Integer.SIZE));
        }

        return this.mixLanes(end - start, lane0, lane1, lane2, lane3);
    }

    /**
     * Mixes a range of a {@code float} array as a whole: the values folded in lanes, each as its raw IEEE 754 bits, then their number and the
     * lanes.
     *
     * @param mixed the values
     * @param start the index of the first value
     * @param end   the index after the last value
     * @return this instance for chaining
     * @throws IndexOutOfBoundsException if the range is outside the array
     */
    public @NotNull StateHash mixFloats(float @NotNull [] mixed, int start, int end) {
        Objects.checkFromToIndex(start, end, mixed.length);

        long lane0 = OFFSET_BASIS;
        long lane1 = OFFSET_BASIS;
        long lane2 = OFFSET_BASIS;
        long lane3 = OFFSET_BASIS;
        int index = start;

        for (; index <= end - LANE_COUNT; index += LANE_COUNT) {
            lane0 = step(lane0, Float.floatToRawIntBits(mixed[index]));
            lane1 = step(lane1, Float.floatToRawIntBits(mixed[index + 1]));
            lane2 = step(lane2, Float.floatToRawIntBits(mixed[index + 2]));
            lane3 = step(lane3, Float.floatToRawIntBits(mixed[index + 3]));
        }

        if (index < end) {
            lane0 = step(lane0, Float.floatToRawIntBits(mixed[index]));
        }

        if (index + 1 < end) {
            lane1 = step(lane1, Float.floatToRawIntBits(mixed[index + 1]));
        }

        if (index + 2 < end) {
            lane2 = step(lane2, Float.floatToRawIntBits(mixed[index + 2]));
        }

        return this.mixLanes(end - start, lane0, lane1, lane2, lane3);
    }

    /**
     * Mixes a range of a {@code boolean} array as a whole: the values folded in lanes, each as {@code 1} or {@code 0}, then their number and the
     * lanes.
     *
     * @param mixed the values
     * @param start the index of the first value
     * @param end   the index after the last value
     * @return this instance for chaining
     * @throws IndexOutOfBoundsException if the range is outside the array
     */
    public @NotNull StateHash mixBooleans(boolean @NotNull [] mixed, int start, int end) {
        Objects.checkFromToIndex(start, end, mixed.length);

        long lane0 = OFFSET_BASIS;
        long lane1 = OFFSET_BASIS;
        long lane2 = OFFSET_BASIS;
        long lane3 = OFFSET_BASIS;
        int index = start;

        for (; index <= end - LANE_COUNT; index += LANE_COUNT) {
            lane0 = step(lane0, mixed[index] ? 1 : 0);
            lane1 = step(lane1, mixed[index + 1] ? 1 : 0);
            lane2 = step(lane2, mixed[index + 2] ? 1 : 0);
            lane3 = step(lane3, mixed[index + 3] ? 1 : 0);
        }

        if (index < end) {
            lane0 = step(lane0, mixed[index] ? 1 : 0);
        }

        if (index + 1 < end) {
            lane1 = step(lane1, mixed[index + 1] ? 1 : 0);
        }

        if (index + 2 < end) {
            lane2 = step(lane2, mixed[index + 2] ? 1 : 0);
        }

        return this.mixLanes(end - start, lane0, lane1, lane2, lane3);
    }

    /**
     * Mixes a range of a {@code byte} array as a whole: the values folded in lanes, each as its signed {@code int} value, then their number and
     * the lanes.
     *
     * @param mixed the values
     * @param start the index of the first value
     * @param end   the index after the last value
     * @return this instance for chaining
     * @throws IndexOutOfBoundsException if the range is outside the array
     */
    public @NotNull StateHash mixBytes(byte @NotNull [] mixed, int start, int end) {
        Objects.checkFromToIndex(start, end, mixed.length);

        long lane0 = OFFSET_BASIS;
        long lane1 = OFFSET_BASIS;
        long lane2 = OFFSET_BASIS;
        long lane3 = OFFSET_BASIS;
        int index = start;

        for (; index <= end - LANE_COUNT; index += LANE_COUNT) {
            lane0 = step(lane0, mixed[index]);
            lane1 = step(lane1, mixed[index + 1]);
            lane2 = step(lane2, mixed[index + 2]);
            lane3 = step(lane3, mixed[index + 3]);
        }

        if (index < end) {
            lane0 = step(lane0, mixed[index]);
        }

        if (index + 1 < end) {
            lane1 = step(lane1, mixed[index + 1]);
        }

        if (index + 2 < end) {
            lane2 = step(lane2, mixed[index + 2]);
        }

        return this.mixLanes(end - start, lane0, lane1, lane2, lane3);
    }

    /**
     * Starts the lane hashes of a sequence of parts, each at {@link #OFFSET_BASIS}: the part at a position mixes its values into the lane of
     * that position ({@link #getLane}), so that the lanes run independently, and {@link #finishLanes()} mixes them into this hash. The lanes of
     * an instance serve one sequence at a time.
     *
     * @return this instance for chaining
     * @throws IllegalStateException if lanes are started and not finished
     */
    public @NotNull StateHash startLanes() {
        if (this.lanesStarted) {
            throw Exceptions.newIllegalStateException("The state hash lanes are started and not finished.");
        }

        StateHash[] started = this.lanes;

        if (started == null) {
            started = new StateHash[LANE_COUNT];

            for (int lane = 0; lane < LANE_COUNT; lane++) {
                started[lane] = new StateHash();
            }

            this.lanes = started;
        }

        for (StateHash lane : started) {
            lane.reset();
        }

        this.lanesStarted = true;

        return this;
    }

    /**
     * Ends the sequence of parts started with {@link #startLanes()}: mixes the hash of each lane as a {@code long}, in lane order.
     *
     * @return this instance for chaining
     * @throws IllegalStateException if no lanes are started
     */
    public @NotNull StateHash finishLanes() {
        StateHash[] started = this.requireStartedLanes();

        this.lanesStarted = false;

        for (StateHash lane : started) {
            this.mixLong(lane.getValue());
        }

        return this;
    }

    /**
     * Starts a new part hash at {@link #OFFSET_BASIS}; the hash goes on.
     *
     * @return this instance for chaining
     */
    public @NotNull StateHash startPart() {
        this.partValue = OFFSET_BASIS;

        return this;
    }

    /**
     * Starts a new hash at {@link #OFFSET_BASIS}, its part hash too, and ends lanes started and not finished.
     *
     * @return this instance for chaining
     */
    public @NotNull StateHash reset() {
        this.value     = OFFSET_BASIS;
        this.partValue = OFFSET_BASIS;

        this.lanesStarted = false;

        return this;
    }

    /**
     * Mixes the number of values of a folded range and its lanes in lane order.
     */
    private @NotNull StateHash mixLanes(int count, long lane0, long lane1, long lane2, long lane3) {
        this.mix(count);
        this.mixLong(lane0);
        this.mixLong(lane1);
        this.mixLong(lane2);

        return this.mixLong(lane3);
    }

    /**
     * Returns the lane hashes started with {@link #startLanes()} and not finished; throws an {@link IllegalStateException} without them.
     */
    private @NotNull StateHash @NotNull [] requireStartedLanes() {
        StateHash[] started = this.lanes;

        if (started == null || !this.lanesStarted) {
            throw Exceptions.newIllegalStateException("The state hash has no started lanes.");
        }

        return started;
    }
}
