package org.fogofwarlabs.sc4j.engine.state.snapshot;

import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Represents a part of a game whose tick code reads values of this machine, such as the listener position of positional sound. The state hash
 * and the state snapshot leave them out.
 * <p>
 * A {@link MachineInputRecord} writes the values at the first run of each tick and reads them back before every repeated run of that tick.
 * <p>
 * Determinism contract: a source writes its values in a fixed order and reads back exactly what it wrote. Writing changes nothing the tick code
 * reads.
 */
public interface MachineInputSource {
    /**
     * Writes the current values that the next tick reads.
     *
     * @param writer the writer of the values
     */
    void writeMachineInputs(@NotNull StateSnapshotWriter writer);

    /**
     * Reads values that {@link #writeMachineInputs} wrote and sets them as the values the next tick reads.
     *
     * @param reader the reader of the values
     * @throws IOException if the values end early or do not fit this source
     */
    void readMachineInputs(@NotNull StateSnapshotReader reader) throws IOException;
}
