package org.fogofwarlabs.sc4j.engine.session;

import org.jetbrains.annotations.NotNull;

/**
 * Says how much owed time a {@link SimulationPacer} keeps: the elapsed time that no tick has used yet. The pacer asks the policy after adding
 * the elapsed time ({@link #limitBeforeTicks}) and after the update's ticks ({@link #limitAfterTicks}). A tick that could not run uses no time.
 * All times are in microseconds.
 * <p>
 * {@link #ONE_TICK} drops the owed time down to one tick duration; {@link #withinLagLimit} keeps it up to a lag limit of a time,
 * {@link #withinLagTicks} up to a lag limit of a number of tick durations.
 * <p>
 * A policy keeps no pacer state; one policy may serve several pacers.
 */
public interface OwedTimePolicy {
    /**
     * The engine default: drops the owed time an update leaves down to one tick duration, also after a tick that could not run.
     */
    @NotNull OwedTimePolicy ONE_TICK = new OneTickOwedTime();

    /**
     * Creates an {@link OwedTimePolicy} instance that keeps the owed time across updates. Once the elapsed time is added, owed time of more
     * than the lag limit beyond one tick duration is reset to one tick duration.
     *
     * @param lagLimitMilliseconds the owed time beyond one tick duration that the schedule keeps in milliseconds, at least {@code 0}
     * @return the created {@link OwedTimePolicy} instance
     * @throws IllegalArgumentException if the lag limit is negative
     */
    static @NotNull OwedTimePolicy withinLagLimit(long lagLimitMilliseconds) {
        return new LagLimitOwedTime(lagLimitMilliseconds);
    }

    /**
     * Creates an {@link OwedTimePolicy} instance that keeps the owed time across updates. Once the elapsed time is added, owed time of more
     * than the lag limit beyond one tick duration is reset to one tick duration; the lag limit is a number of durations of the next tick, so
     * it follows a change of the tick rate.
     *
     * @param lagTicks the tick durations of owed time beyond one tick duration that the schedule keeps, at least {@code 0}
     * @return the created {@link OwedTimePolicy} instance
     * @throws IllegalArgumentException if the lag limit is negative
     */
    static @NotNull OwedTimePolicy withinLagTicks(int lagTicks) {
        return new LagTicksOwedTime(lagTicks);
    }

    /**
     * Limits the owed time once an update added the elapsed time, before any tick of the update runs.
     *
     * @param owedMicroseconds the owed time with the elapsed time added in microseconds, at least {@code 0}
     * @param tickMicroseconds the time the next tick uses in microseconds
     * @return the owed time the update runs ticks from, at least {@code 0}
     */
    long limitBeforeTicks(long owedMicroseconds, long tickMicroseconds);

    /**
     * Limits the owed time an update leaves after its ticks, and the owed time kept when the tick duration changes.
     *
     * @param owedMicroseconds the owed time left in microseconds, at least {@code 0}
     * @param tickMicroseconds the time the next tick uses in microseconds
     * @param stopped          whether a tick could not run and stopped the update
     * @return the owed time kept for the next update, at least {@code 0}
     */
    long limitAfterTicks(long owedMicroseconds, long tickMicroseconds, boolean stopped);
}
