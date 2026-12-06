package org.fogofwarlabs.sc4j.engine.simulation;

import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Represents a part of a game with per-tick local inputs: values of this machine's own that the simulation reads during a tick and that the
 * client supplies before every step (a camera, a pointer, key states), a wall clock read once per tick, or the state of a per-machine
 * generator. The state hash and the state snapshot leave them out.
 * <p>
 * The game's {@link LocalInputRecord} captures the values of every source at the first run of each tick and applies them again at every run
 * again of the tick, so that a run again after a restore reads the values of the first run. At a restore it keeps the live values and applies
 * them at the next first run, so the local person's values never jump back.
 * <p>
 * Determinism contract: a source writes its values in a fixed order and reads exactly what it wrote, in the same order. Capturing changes
 * nothing the simulation reads; applying sets exactly the values the capture wrote.
 */
public interface LocalInputSource {
    /**
     * Writes the values the run of the tick that runs next reads, as they are now: at the first run of the tick, and at a restore to keep the
     * live values for the next first run.
     *
     * @param writer the writer of the values
     */
    void captureLocalInputs(@NotNull StateSnapshotWriter writer);

    /**
     * Reads values that {@link #captureLocalInputs} wrote and sets them as the values the next run reads: before every run again of a tick, and
     * before the next first run after a restore.
     *
     * @param reader the reader of the values
     * @throws IOException if the values end early or do not fit this source
     */
    void applyLocalInputs(@NotNull StateSnapshotReader reader) throws IOException;
}
