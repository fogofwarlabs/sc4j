package org.fogofwarlabs.sc4j.engine.game;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds the duration of one tick of a game, in milliseconds. A game definition's tick rate is the nominal one, the time a tick takes at normal
 * game speed, by which a client shows game time; a running game holds its current one in its clock
 * ({@link org.fogofwarlabs.sc4j.engine.game.tick.GameClock#getTickRate()}), which starts at the nominal one and changes with the game's speed. A
 * client paces the ticks by the current one (a speed multiplier fast-forwards on top of it) and a network session sizes its delays by it; the
 * engine runs a tick the same at any tick rate.
 */
public final class TickRate {
    /**
     * The shortest tick, in milliseconds.
     */
    public static final int MINIMUM_MILLISECONDS = 1;
    /**
     * The tick rate of a game definition that sets none: {@value #DEFAULT_MILLISECONDS} milliseconds per tick.
     */
    public static final @NotNull TickRate DEFAULT = new TickRate(TickRate.DEFAULT_MILLISECONDS);

    /**
     * The milliseconds of {@link #DEFAULT}: twenty ticks per second.
     */
    private static final int DEFAULT_MILLISECONDS = 50;

    /**
     * Creates a {@link TickRate} instance.
     *
     * @param milliseconds the duration of one tick in milliseconds, at least {@value #MINIMUM_MILLISECONDS}
     * @return the created {@link TickRate} instance
     * @throws IllegalArgumentException if the duration is below {@value #MINIMUM_MILLISECONDS}
     */
    public static @NotNull TickRate ofMilliseconds(int milliseconds) {
        if (milliseconds < MINIMUM_MILLISECONDS) {
            throw Exceptions.newIllegalArgumentException("Invalid tick duration: {0} ms", milliseconds);
        }

        return new TickRate(milliseconds);
    }

    private final int milliseconds;

    private TickRate(int milliseconds) {
        this.milliseconds = milliseconds;
    }

    /**
     * @return the duration of one tick in milliseconds
     */
    public int getMilliseconds() {
        return this.milliseconds;
    }


    /**
     * Returns the duration of a number of ticks at this rate.
     *
     * @param ticks the ticks
     * @return the duration in milliseconds
     */
    public long toMilliseconds(long ticks) {
        return ticks * this.milliseconds;
    }

    /**
     * Compares the durations of two tick rates.
     *
     * @param other the other object
     * @return {@code true} if the other object is a {@link TickRate} of the same duration, {@code false} otherwise
     */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof TickRate rate && this.milliseconds == rate.milliseconds;
    }

    /**
     * @return the hash code of the duration
     */
    @Override
    public int hashCode() {
        return Integer.hashCode(this.milliseconds);
    }

    /**
     * @return the duration, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        return "TickRate[" + this.milliseconds + " ms]";
    }
}
