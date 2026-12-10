package org.fogofwarlabs.sc4j.engine.state.snapshot;

import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Represents a part of a game with local state that a restore on this machine brings back: values of this machine that the ticks write and
 * that the state hash and the shared part of a snapshot leave out.
 * <p>
 * A state snapshot holds them in its local section after the shared state. A restore of the shared part only
 * ({@link StateSnapshotBuffer#restoreShared}, {@link StateSnapshot#restoreShared}) leaves them unchanged, and
 * {@link StateSnapshot#withoutLocalSection()} drops them. The systems of a game write and read their local sections in registration order
 * ({@link org.fogofwarlabs.sc4j.engine.game.Game#writeLocalSnapshot}).
 * <p>
 * Determinism contract: as {@link SnapshotContributor}. Nothing of the local section reaches the state hash.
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
