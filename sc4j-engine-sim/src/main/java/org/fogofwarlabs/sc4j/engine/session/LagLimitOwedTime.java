package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

import java.util.concurrent.TimeUnit;

/**
 * Keeps the owed time across updates up to a lag limit beyond one tick duration ({@link OwedTimePolicy#withinLagLimit}).
 */
final class LagLimitOwedTime implements OwedTimePolicy {
    private final long lagLimitMicroseconds;

    /**
     * Creates a {@link LagLimitOwedTime} instance.
     *
     * @param lagLimitMilliseconds the owed time beyond one tick duration that the schedule keeps in milliseconds, at least {@code 0}
     * @throws IllegalArgumentException if the lag limit is negative
     */
    LagLimitOwedTime(long lagLimitMilliseconds) {
        if (lagLimitMilliseconds < 0) {
            throw Exceptions.newIllegalArgumentException("Invalid lag limit: {0}", lagLimitMilliseconds);
        }

        this.lagLimitMicroseconds = TimeUnit.MILLISECONDS.toMicros(lagLimitMilliseconds);
    }

    /**
     * Limits the owed time once an update added the elapsed time, before any tick of the update runs.
     *
     * @param owedMicroseconds the owed time with the elapsed time added in microseconds, at least {@code 0}
     * @param tickMicroseconds the time the next tick uses in microseconds
     * @return one tick duration if the owed time exceeds the lag limit beyond one tick duration, the owed time otherwise
     */
    @Override
    public long limitBeforeTicks(long owedMicroseconds, long tickMicroseconds) {
        return owedMicroseconds - tickMicroseconds > this.lagLimitMicroseconds ? tickMicroseconds : owedMicroseconds;
    }

    /**
     * Limits the owed time an update leaves after its ticks, and the owed time kept when the tick duration changes.
     *
     * @param owedMicroseconds the owed time left in microseconds, at least {@code 0}
     * @param tickMicroseconds the time the next tick uses in microseconds
     * @param stopped          whether a tick could not run and stopped the update
     * @return the owed time unchanged
     */
    @Override
    public long limitAfterTicks(long owedMicroseconds, long tickMicroseconds, boolean stopped) {
        return owedMicroseconds;
    }


    /**
     * @return the policy's name and lag limit, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        return "OwedTimePolicy[lag limit " + this.lagLimitMicroseconds + " us]";
    }
}
