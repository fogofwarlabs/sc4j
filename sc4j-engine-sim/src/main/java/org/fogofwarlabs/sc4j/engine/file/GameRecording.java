package org.fogofwarlabs.sc4j.engine.file;

import org.fogofwarlabs.sc4j.engine.simulation.TickRecorder;
import org.jetbrains.annotations.NotNull;

/**
 * Records one game for a replay file of the format that created it ({@link GameFileFormat#createRecording}): the recorder of the game's
 * simulation ({@link org.fogofwarlabs.sc4j.engine.simulation.Simulation#setRecorder}) that writes the file of what it recorded. A headless task,
 * a client and a server record a game of any format through it.
 */
public interface GameRecording extends TickRecorder {
    /**
     * Writes the file of the game recorded so far.
     *
     * @return the file contents in the format that created the recording
     */
    byte @NotNull [] write();
}
