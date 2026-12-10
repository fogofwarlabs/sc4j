package org.fogofwarlabs.sc4j.engine.state.snapshot;

import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Represents a part of the simulation state that a state snapshot ({@link StateSnapshot}) holds. It writes every value the later ticks depend on
 * and reads them back into the same part of a game created from the same definition and setup.
 * <p>
 * Every {@link StateHashContributor} is a snapshot contributor too. A part without state between ticks writes nothing.
 * <p>
 * Determinism contract: a contributor writes the same values in the same order for the same state, iterates arrays and lists by index, and
 * reads back exactly what it wrote. After {@link #readSnapshot} the part behaves in every later tick as the written part did. Object references
 * are written as slot or type indexes ({@link StateSnapshotWriter#writeType}, {@link StateSnapshotWriter#writePlayer}). A part that a game may
 * lack writes its presence first ({@link StateSnapshotWriter#writePresence}, {@link StateSnapshotReader#readPresence}).
 */
public interface SnapshotContributor {
    /**
     * The revision of a contributor that does not track its changes.
     */
    long UNTRACKED_REVISION = -1L;

    /**
     * Tests whether a part of a composite is ready for snapshots: a snapshot contributor answers {@link #canSnapshot()}, any other
     * {@link StateHashContributor} is not ready, and any other part is ready.
     *
     * @param part the part, such as a system, a computer controller or a strategy
     * @return {@code true} if the part can write and read its state, {@code false} otherwise
     */
    static boolean isSnapshotReady(@NotNull Object part) {
        if (part instanceof SnapshotContributor contributor) {
            return contributor.canSnapshot();
        }

        return !(part instanceof StateHashContributor);
    }

    /**
     * Tests whether this part can write and read its state in its game. If any part returns {@code false}, the game takes no snapshot
     * ({@link org.fogofwarlabs.sc4j.engine.game.Game#canSnapshot()}). A part made of other contributors answers for them too. The answer does not
     * change once the game's systems are attached.
     *
     * @return {@code true} if this part can write and read its state, {@code false} otherwise
     * @implSpec {@code true}.
     */
    default boolean canSnapshot() {
        return true;
    }

    /**
     * Returns the revision of the values this part writes. A capture copies the values of a part from an earlier capture with the same revision
     * ({@link StateSnapshotWriter#writePart}). The revision changes whenever a written value may change, {@link #readSnapshot} included, and never
     * repeats an earlier value.
     *
     * @return the revision, {@code 0} or more, or {@link #UNTRACKED_REVISION} if this part does not track its changes
     * @implSpec {@link #UNTRACKED_REVISION}.
     */
    default long getSnapshotRevision() {
        return UNTRACKED_REVISION;
    }

    /**
     * Writes this part of the simulation state.
     *
     * @param writer the writer of the snapshot
     */
    void writeSnapshot(@NotNull StateSnapshotWriter writer);

    /**
     * Reads this part of the simulation state back, replacing the current values.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early or its values do not fit this part
     */
    void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException;
}
