package org.fogofwarlabs.sc4j.engine.session;

import org.jetbrains.annotations.NotNull;

/**
 * Says how much owed time a {@link SimulationPacer} keeps: the elapsed time that no tick has used yet. The pacer asks its policy at two points
 * of every update: once the elapsed time is added, before any tick runs ({@link #limitBeforeTicks}), and after the update's ticks, whether
 * the update ran out of owed time, ran its most ticks or stopped at a tick that could not run ({@link #limitAfterTicks}). A tick that could not
 * run uses no time, so its time stays owed unless the policy drops it. The pacer hands the owed time and the time of its next tick in
 * microseconds.
 * <p>
 * A game expresses its own schedule through its policy: the engine default drops what an update leaves down to one tick duration
 * ({@link #ONE_TICK}), so a client that falls behind does not catch up in a burst; a schedule that catches up keeps the owed time up to a lag
 * limit and starts again with one tick due only beyond it ({@link #withinLagLimit}), so the ticks a missing network turn held back run once the
 * turn arrived.
 * <p>
 * A policy only computes; it keeps no state of a pacer, so one policy may serve several pacers.
 */
public interface OwedTimePolicy {
    /**
     * The engine default: the owed time an update leaves, also after a tick that could not run, is dropped down to one tick duration; the
     * elapsed time is kept whole until the ticks ran.
     */
    @NotNull OwedTimePolicy ONE_TICK = new OneTickOwedTime();

    /**
     * Creates an {@link OwedTimePolicy} instance that keeps the owed time across updates, also the time of ticks that could not run, until it
     * exceeds a lag limit: once the elapsed time is added, owed time of more than the lag limit beyond one tick duration starts the schedule
     * again with one tick due.
     *
     * @param lagLimitMilliseconds the owed time beyond one tick duration that the schedule keeps in milliseconds, at least {@code 0}
     * @return the created {@link OwedTimePolicy} instance
     * @throws IllegalArgumentException if the lag limit is negative
     */
    static @NotNull OwedTimePolicy withinLagLimit(long lagLimitMilliseconds) {
        return new LagLimitOwedTime(lagLimitMilliseconds);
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
