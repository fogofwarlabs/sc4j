package org.fogofwarlabs.sc4j.engine.state.snapshot;

import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Represents a part of a game whose tick code reads values of the machine it runs on, which differ between machines and between two runs of
 * the same tick: for example the position of the listener of positional sound, a value the client supplies before every step, or the state of
 * a generator of the machine's own. The state hash and the state snapshot leave them out. A game whose tick code reads no such value needs no
 * source.
 * <p>
 * The game's {@link MachineInputRecord} writes the values of every source at the first run of each tick and reads them back at every run again
 * of the tick, so that a run again after a restore reads the values of the first run. At a restore it keeps the live values and reads them back
 * at the next first run, so the values this machine supplies never jump back.
 * <p>
 * Determinism contract: a source writes its values in a fixed order and reads exactly what it wrote, in the same order. Writing changes nothing
 * the tick code reads; reading sets exactly the values the write wrote.
 */
public interface MachineInputSource {
    /**
     * Writes the values the run of the tick that runs next reads, as they are now: at the first run of the tick, and at a restore to keep the
     * live values for the next first run.
     *
     * @param writer the writer of the values
     */
    void writeMachineInputs(@NotNull StateSnapshotWriter writer);

    /**
     * Reads values that {@link #writeMachineInputs} wrote and sets them as the values the next run reads: before every run again of a tick, and
     * before the next first run after a restore.
     *
     * @param reader the reader of the values
     * @throws IOException if the values end early or do not fit this source
     */
    void readMachineInputs(@NotNull StateSnapshotReader reader) throws IOException;
}
