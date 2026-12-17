package org.fogofwarlabs.sc4j.engine.file;

import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.TickRecorder;
import org.jetbrains.annotations.NotNull;

/**
 * Records one game into a replay of the format that created it ({@link GameFileFormat#createRecording}). It is set as the recorder of
 * the game's simulation ({@link Simulation#setRecorder}).
 */
public interface GameRecording extends TickRecorder {
    /**
     * Writes the file of the game recorded so far.
     *
     * @return the file contents in the format that created the recording
     */
    byte @NotNull [] write();
}
