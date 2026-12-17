package org.fogofwarlabs.sc4j.engine.file;

import org.fogofwarlabs.sc4j.engine.simulation.TickInputs;

/**
 * Supplies the commands of a replay to the simulation that plays it back ({@link GamePlayback#createInputs}) and compares the replayed game
 * with the recorded state hash checkpoints, if the format records any.
 */
public interface PlaybackInputs extends TickInputs {
    /**
     * @return the number of checkpoints that did not match so far, {@code 0} for a format without checkpoints
     */
    int getMismatchCount();
}
