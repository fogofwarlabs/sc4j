package org.fogofwarlabs.sc4j.engine.client.input;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.simulation.StatePart;
import org.jetbrains.annotations.NotNull;

import java.util.Arrays;
import java.util.function.LongSupplier;

/**
 * Pairs presses of the left, right and middle buttons close to each other within an interval into double presses. The three buttons share the
 * last press position and keep their own press times. The press after a double press starts a new pair. Other buttons never double-press and
 * do not change the state.
 */
public final class DoublePressDetector {
    /**
     * The default double-press interval in milliseconds.
     */
    public static final long DEFAULT_TIME_LIMIT = 500;
    /**
     * The default double-press distance in pixels.
     */
    public static final int DEFAULT_DISTANCE_LIMIT = 4;

    /**
     * The buttons tracked separately: left, right, middle.
     */
    private static final int TRACKED_BUTTON_COUNT = 3;
    /**
     * The press time of a button without an earlier press: far enough in the past that no press pairs with it.
     */
    private static final long NO_PRESS_TIME = Long.MIN_VALUE / 2;

    private static void checkTimeLimit(long timeLimit) {
        if (timeLimit <= 0) {
            throw Exceptions.newIllegalArgumentException("Invalid double-press interval: {0}", timeLimit);
        }
    }

    private static void checkDistanceLimit(int distanceLimit) {
        if (distanceLimit < 0) {
            throw Exceptions.newIllegalArgumentException("Invalid double-press distance: {0}", distanceLimit);
        }
    }


    private long timeLimit;
    private int distanceLimit;

    private final long @NotNull [] lastTimes;
    private int lastX;
    private int lastY;

    /**
     * Creates a {@link DoublePressDetector} instance with the {@link #DEFAULT_TIME_LIMIT} interval, the {@link #DEFAULT_DISTANCE_LIMIT}
     * distance and without earlier presses.
     */
    public DoublePressDetector() {
        this(DEFAULT_TIME_LIMIT, DEFAULT_DISTANCE_LIMIT);
    }

    /**
     * Creates a {@link DoublePressDetector} instance without earlier presses.
     *
     * @param timeLimit     the double-press interval in milliseconds; a second press must come sooner
     * @param distanceLimit the double-press distance in pixels; a second press must be no farther across or down, {@code 0} for the same pixel
     * @throws IllegalArgumentException if the interval is not positive or the distance is negative
     */
    public DoublePressDetector(long timeLimit, int distanceLimit) {
        checkTimeLimit(timeLimit);
        checkDistanceLimit(distanceLimit);

        this.timeLimit     = timeLimit;
        this.distanceLimit = distanceLimit;

        this.lastTimes = new long[TRACKED_BUTTON_COUNT];
        Arrays.fill(this.lastTimes, NO_PRESS_TIME);
        this.lastX = Integer.MIN_VALUE;
        this.lastY = Integer.MIN_VALUE;
    }

    /**
     * @return the double-press interval in milliseconds
     */
    public long getTimeLimit() {
        return this.timeLimit;
    }

    /**
     * Sets the double-press interval; the next press compares with it.
     *
     * @param timeLimit the double-press interval in milliseconds; a second press must come sooner
     * @throws IllegalArgumentException if the interval is not positive
     */
    public void setTimeLimit(long timeLimit) {
        checkTimeLimit(timeLimit);

        this.timeLimit = timeLimit;
    }

    /**
     * @return the double-press distance in pixels
     */
    public int getDistanceLimit() {
        return this.distanceLimit;
    }

    /**
     * Sets the double-press distance; the next press compares with it.
     *
     * @param distanceLimit the double-press distance in pixels; a second press must be no farther across or down, {@code 0} for the same pixel
     * @throws IllegalArgumentException if the distance is negative
     */
    public void setDistanceLimit(int distanceLimit) {
        checkDistanceLimit(distanceLimit);

        this.distanceLimit = distanceLimit;
    }


    /**
     * Registers a button press and checks whether it is a double press: a press of the left, right or middle button no farther than
     * the distance from the last press, sooner than the interval after this button's last press.
     *
     * @param button the button
     * @param time   the press time in milliseconds
     * @param x      the pixel column the presses compare
     * @param y      the pixel row the presses compare
     * @return {@code true} if the press is a double press, {@code false} otherwise
     */
    public boolean press(@NotNull PointerButton button, long time, int x, int y) {
        int index = button.ordinal();

        if (index >= TRACKED_BUTTON_COUNT) {
            return false;
        }

        boolean near = Math.abs((long) x - this.lastX) <= this.distanceLimit && Math.abs((long) y - this.lastY) <= this.distanceLimit;
        boolean doubled = near && time - this.lastTimes[index] < this.timeLimit;

        this.lastX            = x;
        this.lastY            = y;
        this.lastTimes[index] = doubled ? time - this.timeLimit : time;

        return doubled;
    }

    /**
     * Saves the last presses with the time since them. The restore sets them the same time before the time of the clock.
     *
     * @param clock the clock of the press times in milliseconds
     * @return the saved values
     */
    public StatePart.@NotNull SavedValues savePresses(@NotNull LongSupplier clock) {
        long savedTime = clock.getAsLong();
        long[] savedTimes = this.lastTimes.clone();
        int savedX = this.lastX;
        int savedY = this.lastY;

        return () -> {
            long elapsed = clock.getAsLong() - savedTime;

            for (int index = 0; index < savedTimes.length; index++) {
                this.lastTimes[index] = savedTimes[index] + elapsed;
            }

            this.lastX = savedX;
            this.lastY = savedY;
        };
    }
}
