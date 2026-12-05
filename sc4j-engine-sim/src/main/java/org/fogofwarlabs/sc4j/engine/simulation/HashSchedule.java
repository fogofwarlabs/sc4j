package org.fogofwarlabs.sc4j.engine.simulation;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

/**
 * Says at which ticks a state hash is taken: every tick after the first whose number is a multiple of an interval, or none. A
 * {@link Simulation} takes its periodic hashes by it, a replay recorder its checkpoints and a rollback session its exchanged hashes.
 * <p>
 * A schedule is immutable.
 */
public final class HashSchedule {
    /**
     * The interval of the schedule without hashes.
     */
    public static final int NO_INTERVAL = 0;
    /**
     * The schedule without hashes.
     */
    public static final @NotNull HashSchedule NONE = new HashSchedule(NO_INTERVAL);
    /**
     * The schedule of a hash at every tick after the first.
     */
    public static final @NotNull HashSchedule EVERY_TICK = new HashSchedule(1);

    /**
     * Returns the schedule of a hash every interval ticks.
     *
     * @param interval the ticks between two hashes, at least {@code 1}
     * @return the schedule
     * @throws IllegalArgumentException if the interval is below {@code 1}
     */
    public static @NotNull HashSchedule every(int interval) {
        if (interval < 1) {
            throw Exceptions.newIllegalArgumentException("Invalid hash interval: {0}", interval);
        }

        return interval == EVERY_TICK.interval ? EVERY_TICK : new HashSchedule(interval);
    }


    private final int interval;

    private HashSchedule(int interval) {
        this.interval = interval;
    }

    /**
     * @return the ticks between two hashes, {@link #NO_INTERVAL} for the schedule without hashes
     */
    public int getInterval() {
        return this.interval;
    }

    /**
     * Tests whether the hash of a tick is taken: a tick after the first whose number is a multiple of the interval.
     *
     * @param tick the tick
     * @return {@code true} if the hash of the tick is taken, {@code false} otherwise
     */
    public boolean isHashTick(int tick) {
        return this.interval != NO_INTERVAL && tick > 0 && tick % this.interval == 0;
    }


    /**
     * @return the text of the schedule, for logs
     */
    @Override
    public @NotNull String toString() {
        return this.interval == NO_INTERVAL ? "no hashes" : "a hash every " + this.interval + " ticks";
    }
}
