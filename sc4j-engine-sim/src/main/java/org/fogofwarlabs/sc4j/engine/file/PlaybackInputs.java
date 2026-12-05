package org.fogofwarlabs.sc4j.engine.file;

import org.fogofwarlabs.sc4j.engine.simulation.TickInputs;

/**
 * Hands the commands of a replay over to the simulation that plays it back ({@link GamePlayback#createInputs}) and compares the replayed game
 * with the state hash checkpoints the recording took, if its format records any.
 */
public interface PlaybackInputs extends TickInputs {
    /**
     * @return the checkpoints the replayed game did not reach so far: it runs differently from the recorded game, {@code 0} for a format without checkpoints
     */
    int getMismatchCount();
}
