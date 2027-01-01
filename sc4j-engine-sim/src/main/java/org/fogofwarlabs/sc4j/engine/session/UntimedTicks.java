package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.engine.game.TickRate;

/**
 * Determines whether the next tick of a {@link SimulationPacer} takes no time, a duration that a {@link TickRate} cannot express. An update whose
 * next tick is untimed runs up to a fixed number of ticks regardless of the elapsed time and keeps no owed time
 * ({@link SimulationPacer#setUntimedTicks}). A game whose ticks can have no duration sets it on its pacer.
 */
public interface UntimedTicks {
    /**
     * @return {@code true} if the game's next tick takes no time, {@code false} if it takes the time of the pacer's tick rate
     */
    boolean isNextTickUntimed();

    /**
     * @return the most untimed ticks one update runs at normal speed, at least {@code 1}; at a higher speed the most is that many times the speed
     */
    int getTicksPerUpdate();

    /**
     * Returns the client time that an advance of a {@link SimulationControl} adds for the next tick if it is untimed. The time has no effect on a
     * pacer that is not held. The default is {@code 0}, so the client time does not change.
     *
     * @return the client time in microseconds, at least {@code 0}
     */
    default long getClientMicroseconds() {
        return 0L;
    }
}
