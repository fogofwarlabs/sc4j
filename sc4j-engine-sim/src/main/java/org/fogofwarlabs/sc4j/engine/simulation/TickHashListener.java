package org.fogofwarlabs.sc4j.engine.simulation;

/**
 * Receives the state hashes of ticks, such as the periodic hashes of a {@link Simulation} ({@link HashSchedule}).
 */
@FunctionalInterface
public interface TickHashListener {
    /**
     * Called when the state hash of a tick is taken.
     *
     * @param tick the tick the hash belongs to
     * @param hash the state hash before the tick's commands ({@link Simulation#computeTickHash()} or {@link Simulation#computeSharedTickHash()})
     */
    void onTickHash(int tick, long hash);
}
