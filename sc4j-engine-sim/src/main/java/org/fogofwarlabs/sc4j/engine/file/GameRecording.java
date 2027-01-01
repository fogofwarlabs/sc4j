package org.fogofwarlabs.sc4j.engine.file;

import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.SimulationState;
import org.fogofwarlabs.sc4j.engine.simulation.StatePart;
import org.fogofwarlabs.sc4j.engine.simulation.TickRecorder;
import org.jetbrains.annotations.NotNull;

/**
 * Records one game into a replay of the format that created it ({@link GameFileFormat#createRecording}). It is set as the recorder of
 * the game's simulation ({@link Simulation#setRecorder}). A recording goes back to a saved state with its game ({@link SimulationState}).
 */
public interface GameRecording extends TickRecorder, StatePart {
    /**
     * Writes the file of the game recorded so far. May be called from another thread than the one that runs the ticks, also while a tick runs.
     *
     * @return the file contents in the format that created the recording
     */
    byte @NotNull [] write();
}
