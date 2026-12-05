package org.fogofwarlabs.sc4j.engine.session;

import org.jetbrains.annotations.NotNull;

/**
 * Drops the owed time an update leaves down to one tick duration: the engine default {@link OwedTimePolicy#ONE_TICK}.
 */
final class OneTickOwedTime implements OwedTimePolicy {
    /**
     * Limits the owed time once an update added the elapsed time, before any tick of the update runs.
     *
     * @param owedMilliseconds the owed time with the elapsed time added, at least {@code 0}
     * @param tickMilliseconds the current tick duration
     * @return the owed time unchanged
     */
    @Override
    public long limitBeforeTicks(long owedMilliseconds, long tickMilliseconds) {
        return owedMilliseconds;
    }

    /**
     * Limits the owed time an update leaves after its ticks, and the owed time kept when the tick duration changes.
     *
     * @param owedMilliseconds the owed time left, at least {@code 0}
     * @param tickMilliseconds the current tick duration
     * @param stopped          whether a tick could not run and stopped the update
     * @return the owed time, at most one tick duration
     */
    @Override
    public long limitAfterTicks(long owedMilliseconds, long tickMilliseconds, boolean stopped) {
        return Math.min(owedMilliseconds, tickMilliseconds);
    }


    /**
     * @return the policy's name, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        return "OwedTimePolicy[one tick]";
    }
}
