package org.fogofwarlabs.sc4j.engine.state.snapshot;

import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Represents a part of a game with local state that a restore on this machine brings back: this machine's own values that the simulation writes
 * inside its ticks, such as the local person's interface marks, which the state hash and the shared part of the state snapshot leave out. A
 * state snapshot holds them in its local section, after the shared state ({@link StateSnapshotBuffer}); a restore reads them back after the
 * shared state, a restore of the shared part only ({@link StateSnapshotBuffer#restoreShared}, {@link StateSnapshot#restoreShared}) leaves them as
 * they are, and a snapshot that goes to another machine, such as the start snapshot of a replay, leaves the local section out
 * ({@link StateSnapshot#withoutLocalSection()}).
 * <p>
 * Every system of a game that implements it writes and reads its local values in the local section, in registration order
 * ({@link org.fogofwarlabs.sc4j.engine.game.Game#writeLocalSnapshot}). Local state that the local section does not hold is rebuilt after every
 * restore ({@link LocalStateRebuilder}), after the local section was read.
 * <p>
 * Determinism contract: as {@link SnapshotContributor}: the same values in the same order for the same local state, read back exactly as
 * written. Nothing of the local section reaches the state hash.
 */
public interface LocalSnapshotContributor {
    /**
     * Writes the local values of this part into the local section of a state snapshot.
     *
     * @param writer the writer of the snapshot
     */
    void writeLocalSnapshot(@NotNull StateSnapshotWriter writer);

    /**
     * Reads the local values of this part back from the local section of a state snapshot, replacing the current values.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the local section ends early or its values do not fit this part
     */
    void readLocalSnapshot(@NotNull StateSnapshotReader reader) throws IOException;
}
