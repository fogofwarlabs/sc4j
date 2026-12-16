package org.fogofwarlabs.sc4j.engine.simulation;

/**
 * Hears the periodic hash points of a {@link Simulation} ({@link HashSchedule}): the state of a tick before its commands. The listener takes
 * the hashes it needs itself, such as {@link Simulation#computeSharedTickHash()}.
 */
@FunctionalInterface
public interface HashPointListener {
    /**
     * Called at the hash point of a tick: after the tick and its inputs are prepared, before its commands.
     *
     * @param tick the tick
     */
    void onHashPoint(int tick);
}
