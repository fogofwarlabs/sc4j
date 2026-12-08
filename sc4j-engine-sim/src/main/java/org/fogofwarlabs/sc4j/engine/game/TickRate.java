package org.fogofwarlabs.sc4j.engine.game;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds the duration of one tick of a game, in microseconds. A game definition's tick rate is the nominal one, the time a tick takes at normal
 * game speed, by which a client shows game time; a running game holds its current one in its clock
 * ({@link org.fogofwarlabs.sc4j.engine.game.tick.GameClock#getTickRate()}), which starts at the nominal one and changes with the game's speed. A
 * client paces the ticks by the current one (a speed multiplier fast-forwards on top of it) and a network session sizes its delays by it; the
 * engine runs a tick the same at any tick rate.
 * <p>
 * The rate is held as a period: a number of ticks ({@link #getPeriodTicks()}) that take a whole number of microseconds
 * ({@link #getPeriodMicroseconds()}), in lowest terms. A tick of a whole number of microseconds is a period of one tick; a rate of a whole
 * number of ticks per second, such as 60 or 30, is exact as well ({@link #ofTicksPerSecond}), so the duration of any number of ticks
 * ({@link #toMicroseconds(long)}) does not drift. Two rates of the same period are equal.
 */
public final class TickRate {
    /**
     * The shortest tick, in microseconds: one millisecond.
     */
    public static final int MINIMUM_MICROSECONDS = 1000;
    /**
     * The most ticks per second: one tick per {@value #MINIMUM_MICROSECONDS} microseconds.
     */
    public static final int MAXIMUM_TICKS_PER_SECOND = 1000;
    /**
     * The tick rate of a game definition that sets none: {@value #DEFAULT_MICROSECONDS} microseconds per tick, twenty ticks per second.
     */
    public static final @NotNull TickRate DEFAULT = new TickRate(TickRate.DEFAULT_MICROSECONDS, 1);

    /**
     * The microseconds of {@link #DEFAULT}.
     */
    private static final int DEFAULT_MICROSECONDS = 50_000;
    /**
     * The microseconds of one millisecond.
     */
    private static final int MICROSECONDS_PER_MILLISECOND = 1000;
    /**
     * The microseconds of one second.
     */
    private static final int MICROSECONDS_PER_SECOND = 1_000_000;
    /**
     * The nanoseconds of one microsecond.
     */
    private static final long NANOSECONDS_PER_MICROSECOND = 1000L;
    /**
     * The odd multiplier of the hash code.
     */
    private static final int HASH_MULTIPLIER = 31;

    /**
     * Creates a {@link TickRate} instance of a tick of a whole number of microseconds.
     *
     * @param microseconds the duration of one tick in microseconds, at least {@value #MINIMUM_MICROSECONDS}
     * @return the created {@link TickRate} instance
     * @throws IllegalArgumentException if the duration is below {@value #MINIMUM_MICROSECONDS} microseconds
     */
    public static @NotNull TickRate ofMicroseconds(int microseconds) {
        return ofPeriod(microseconds, 1);
    }

    /**
     * Creates a {@link TickRate} instance of a tick of a whole number of milliseconds.
     *
     * @param milliseconds the duration of one tick in milliseconds, at least {@code 1}
     * @return the created {@link TickRate} instance
     * @throws IllegalArgumentException if the duration is below one millisecond or above {@link Integer#MAX_VALUE} microseconds
     */
    public static @NotNull TickRate ofMilliseconds(int milliseconds) {
        long microseconds = (long) milliseconds * MICROSECONDS_PER_MILLISECOND;

        if (microseconds < MINIMUM_MICROSECONDS || microseconds > Integer.MAX_VALUE) {
            throw Exceptions.newIllegalArgumentException("Invalid tick duration: {0} ms", milliseconds);
        }

        return ofPeriod((int) microseconds, 1);
    }

    /**
     * Creates a {@link TickRate} instance of a whole number of ticks per second, exact also where one tick is no whole number of microseconds.
     *
     * @param ticksPerSecond the ticks per second, from {@code 1} up to {@value #MAXIMUM_TICKS_PER_SECOND}
     * @return the created {@link TickRate} instance
     * @throws IllegalArgumentException if the ticks per second are outside {@code 1} to {@value #MAXIMUM_TICKS_PER_SECOND}
     */
    public static @NotNull TickRate ofTicksPerSecond(int ticksPerSecond) {
        if (ticksPerSecond < 1 || ticksPerSecond > MAXIMUM_TICKS_PER_SECOND) {
            throw Exceptions.newIllegalArgumentException("Invalid ticks per second: {0}", ticksPerSecond);
        }

        return ofPeriod(MICROSECONDS_PER_SECOND, ticksPerSecond);
    }

    /**
     * Creates a {@link TickRate} instance of a number of ticks that take a whole number of microseconds, kept in lowest terms.
     *
     * @param microseconds the duration of the ticks in microseconds
     * @param ticks        the number of ticks, at least {@code 1}
     * @return the created {@link TickRate} instance
     * @throws IllegalArgumentException if the number of ticks is below {@code 1} or one tick is shorter than {@value #MINIMUM_MICROSECONDS} microseconds
     */
    public static @NotNull TickRate ofPeriod(int microseconds, int ticks) {
        if (ticks < 1 || microseconds < (long) MINIMUM_MICROSECONDS * ticks) {
            throw Exceptions.newIllegalArgumentException("Invalid tick period: {0} us for {1} ticks", microseconds, ticks);
        }

        int divisor = greatestCommonDivisor(microseconds, ticks);

        return new TickRate(microseconds / divisor, ticks / divisor);
    }

    private static int greatestCommonDivisor(int first, int second) {
        int dividend = first;
        int divisor = second;

        while (divisor != 0) {
            int remainder = dividend % divisor;

            dividend = divisor;
            divisor  = remainder;
        }

        return dividend;
    }

    private final int periodMicroseconds;
    private final int periodTicks;

    private TickRate(int periodMicroseconds, int periodTicks) {
        this.periodMicroseconds = periodMicroseconds;
        this.periodTicks        = periodTicks;
    }

    /**
     * @return the duration of the period in microseconds, in lowest terms with {@link #getPeriodTicks()}
     */
    public int getPeriodMicroseconds() {
        return this.periodMicroseconds;
    }

    /**
     * @return the number of ticks of the period, in lowest terms with {@link #getPeriodMicroseconds()}: {@code 1} for a tick of a whole number of microseconds
     */
    public int getPeriodTicks() {
        return this.periodTicks;
    }

    /**
     * @return the duration of one tick in microseconds, rounded to the nearest
     */
    public int getMicroseconds() {
        return (int) ((this.periodMicroseconds + this.periodTicks / 2L) / this.periodTicks);
    }

    /**
     * @return the duration of one tick in milliseconds, rounded to the nearest, at least {@code 1}
     */
    public int getMilliseconds() {
        long periodMilliseconds = (long) this.periodTicks * MICROSECONDS_PER_MILLISECOND;

        return (int) ((this.periodMicroseconds + periodMilliseconds / 2L) / periodMilliseconds);
    }


    /**
     * Returns the duration of a number of ticks at this rate, exact up to the last whole microsecond.
     *
     * @param ticks the ticks, {@code 0} or more
     * @return the duration in microseconds, rounded down
     */
    public long toMicroseconds(long ticks) {
        return ticks / this.periodTicks * this.periodMicroseconds + ticks % this.periodTicks * this.periodMicroseconds / this.periodTicks;
    }

    /**
     * Returns the duration of a number of ticks at this rate.
     *
     * @param ticks the ticks, {@code 0} or more
     * @return the duration in milliseconds, rounded down
     */
    public long toMilliseconds(long ticks) {
        return this.toMicroseconds(ticks) / MICROSECONDS_PER_MILLISECOND;
    }

    /**
     * Returns the duration of a number of ticks at this rate.
     *
     * @param ticks the ticks, {@code 0} or more
     * @return the duration in nanoseconds, rounded down
     */
    public long toNanoseconds(long ticks) {
        return this.toMicroseconds(ticks) * NANOSECONDS_PER_MICROSECOND;
    }

    /**
     * Returns the first tick that starts at or after a time at this rate.
     *
     * @param microseconds the time in microseconds, {@code 0} or more
     * @return the tick: the time divided by the duration of one tick, rounded up
     */
    public long toTicks(long microseconds) {
        return Math.ceilDiv(microseconds * this.periodTicks, this.periodMicroseconds);
    }

    /**
     * Compares the periods of two tick rates.
     *
     * @param other the other object
     * @return {@code true} if the other object is a {@link TickRate} of the same period, {@code false} otherwise
     */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof TickRate rate && this.periodMicroseconds == rate.periodMicroseconds && this.periodTicks == rate.periodTicks;
    }

    /**
     * @return the hash code of the period
     */
    @Override
    public int hashCode() {
        return HASH_MULTIPLIER * this.periodMicroseconds + this.periodTicks;
    }

    /**
     * @return the duration of the period, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        if (this.periodTicks == 1) {
            return "TickRate[" + this.periodMicroseconds + " us]";
        }

        return "TickRate[" + this.periodMicroseconds + " us / " + this.periodTicks + " ticks]";
    }
}
