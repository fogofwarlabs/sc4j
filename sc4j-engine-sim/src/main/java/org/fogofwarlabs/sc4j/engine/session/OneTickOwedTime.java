package org.fogofwarlabs.sc4j.engine.session;

import org.jetbrains.annotations.NotNull;

/**
 * Drops the owed time an update leaves down to one tick duration: the engine default {@link OwedTimePolicy#ONE_TICK}.
 */
final class OneTickOwedTime implements OwedTimePolicy {
    /**
     * Limits the owed time once an update added the elapsed time, before any tick of the update runs.
     *
     * @param owedMicroseconds the owed time with the elapsed time added in microseconds, at least {@code 0}
     * @param tickMicroseconds the time the next tick uses in microseconds
     * @return the owed time unchanged
     */
    @Override
    public long limitBeforeTicks(long owedMicroseconds, long tickMicroseconds) {
        return owedMicroseconds;
    }

    /**
     * Limits the owed time an update leaves after its ticks, and the owed time kept when the tick duration changes.
     *
     * @param owedMicroseconds the owed time left in microseconds, at least {@code 0}
     * @param tickMicroseconds the time the next tick uses in microseconds
     * @param stopped          whether a tick could not run and stopped the update
     * @return the owed time, at most one tick duration
     */
    @Override
    public long limitAfterTicks(long owedMicroseconds, long tickMicroseconds, boolean stopped) {
        return Math.min(owedMicroseconds, tickMicroseconds);
    }


    /**
     * @return the policy's name, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        return "OwedTimePolicy[one tick]";
    }
}
