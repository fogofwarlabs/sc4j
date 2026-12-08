package org.fogofwarlabs.sc4j.engine.state.snapshot;

import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Represents a part of the simulation state that a state snapshot ({@link StateSnapshot}) holds: it writes every value the later ticks of its
 * game depend on and reads them back into the same part of another game created from the same definition and setup.
 * <p>
 * Every part that contributes to the state hash is a snapshot contributor too, and so is a part with state the hash leaves out (an order
 * queue pool, the sorted edges of a spatial index, a computer player's plan). A part that holds no state between ticks (caches rebuilt every
 * tick, values derived from the definition or the setup) writes nothing. A part that keeps state without a snapshot form in some games says so
 * there ({@link #canSnapshot()}), and such a game takes no snapshot.
 * <p>
 * Determinism contract: a contributor writes the same values in the same order for the same state, iterates arrays and lists by index, and
 * reads exactly what it wrote, in the same order. After {@link #readSnapshot} the part behaves in every later tick as the written part did.
 * Object references are written as their slot or type index ({@link StateSnapshotWriter#writeType}, {@link StateSnapshotWriter#writePlayer}) and read
 * back as the objects of the reading game. A part that a game may lack writes whether it exists in front of its values
 * ({@link StateSnapshotWriter#writePresence}), and the reader checks that against the reading game's part ({@link StateSnapshotReader#readPresence}).
 * <p>
 * A contributor may track its changes ({@link #getSnapshotRevision()}): a capture then copies its values from an earlier capture with the same
 * revision instead of letting it write them again. A contributor that does not track them writes its values at every capture.
 */
public interface SnapshotContributor {
    /**
     * The revision of a contributor that does not track its changes: every capture lets it write its values.
     */
    long UNTRACKED_REVISION = -1L;

    /**
     * Tests whether a part of a composite is ready for snapshots in its game: a snapshot contributor answers itself ({@link #canSnapshot()}),
     * a {@link StateHashContributor} that is no snapshot contributor cannot, and any other part holds no state the snapshot misses.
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
     * Tests whether this part can write and read its state in its game. A part that keeps state without a snapshot form in some games, such as a
     * mod's runtime that a map brings, returns {@code false} there; its game then writes and reads no snapshot
     * ({@link org.fogofwarlabs.sc4j.engine.game.Game#canSnapshot()}), so it runs forward only and nothing restores it without that state. A part
     * made of other contributors answers for them too. The answer holds for the whole game once its systems are attached: the consumers of
     * snapshots ask once, before their first capture.
     *
     * @return {@code true} if this part can write and read its state, {@code false} otherwise
     * @implSpec {@code true}.
     */
    default boolean canSnapshot() {
        return true;
    }

    /**
     * Returns the revision of the values this part writes: a capture that holds this part with the same revision holds the values this part
     * would write now, so a later capture copies them from there ({@link StateSnapshotWriter#writePart}). The revision changes whenever a written
     * value may change, a read of a snapshot ({@link #readSnapshot}) included, and never takes a value it had before with other values, such as
     * a counter that every change increases.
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
     * @throws IOException if the snapshot ends early or its values do not fit this part (another size, an unknown reference or a part one side lacks)
     */
    void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException;
}
