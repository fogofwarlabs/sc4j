package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

/**
 * Keeps the owed time across updates up to a lag limit beyond one tick duration ({@link OwedTimePolicy#withinLagLimit}).
 */
final class LagLimitOwedTime implements OwedTimePolicy {
    private final long lagLimitMilliseconds;

    /**
     * Creates a {@link LagLimitOwedTime} instance.
     *
     * @param lagLimitMilliseconds the owed time beyond one tick duration that the schedule keeps, at least {@code 0}
     * @throws IllegalArgumentException if the lag limit is negative
     */
    LagLimitOwedTime(long lagLimitMilliseconds) {
        if (lagLimitMilliseconds < 0) {
            throw Exceptions.newIllegalArgumentException("Invalid lag limit: {0}", lagLimitMilliseconds);
        }

        this.lagLimitMilliseconds = lagLimitMilliseconds;
    }

    /**
     * Limits the owed time once an update added the elapsed time, before any tick of the update runs.
     *
     * @param owedMilliseconds the owed time with the elapsed time added, at least {@code 0}
     * @param tickMilliseconds the current tick duration
     * @return one tick duration if the owed time exceeds the lag limit beyond one tick duration, the owed time otherwise
     */
    @Override
    public long limitBeforeTicks(long owedMilliseconds, long tickMilliseconds) {
        return owedMilliseconds - tickMilliseconds > this.lagLimitMilliseconds ? tickMilliseconds : owedMilliseconds;
    }

    /**
     * Limits the owed time an update leaves after its ticks, and the owed time kept when the tick duration changes.
     *
     * @param owedMilliseconds the owed time left, at least {@code 0}
     * @param tickMilliseconds the current tick duration
     * @param stopped          whether a tick could not run and stopped the update
     * @return the owed time unchanged
     */
    @Override
    public long limitAfterTicks(long owedMilliseconds, long tickMilliseconds, boolean stopped) {
        return owedMilliseconds;
    }


    /**
     * @return the policy's name and lag limit, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        return "OwedTimePolicy[lag limit " + this.lagLimitMilliseconds + " ms]";
    }
}
