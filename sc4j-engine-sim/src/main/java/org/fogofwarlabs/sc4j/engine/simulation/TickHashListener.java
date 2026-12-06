package org.fogofwarlabs.sc4j.engine.simulation;

/**
 * Receives state hashes of ticks, for example the periodic hashes of a {@link Simulation} ({@link HashSchedule}) to compare them with another
 * run, or the confirmed hashes of a network session.
 */
@FunctionalInterface
public interface TickHashListener {
    /**
     * Called when the state hash of a tick is taken.
     *
     * @param tick the tick the hash belongs to
     * @param hash the state hash of the tick, between ticks before the tick's commands: the full one of a simulation's periodic hashes ({@link Simulation#computeTickHash()}), the shared one of a network session ({@link Simulation#computeSharedTickHash()})
     */
    void onTickHash(int tick, long hash);
}
