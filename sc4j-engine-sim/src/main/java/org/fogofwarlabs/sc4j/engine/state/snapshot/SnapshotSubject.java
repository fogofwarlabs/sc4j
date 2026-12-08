package org.fogofwarlabs.sc4j.engine.state.snapshot;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.type.TypeResolver;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Represents what a state snapshot captures and restores: a whole simulation state with its tick, its state hash, the content its type
 * references name and the players its player references name, and the local state of this machine that a restore on it brings back. The game is
 * one ({@link org.fogofwarlabs.sc4j.engine.game.Game}).
 * <p>
 * A snapshot holds the shared state ({@link #writeSnapshot}), which the state hash covers, and after it the local section
 * ({@link #writeLocalSnapshot}), which no state hash covers and which a snapshot sent to another machine leaves out
 * ({@link StateSnapshot#withoutLocalSection()}).
 */
public interface SnapshotSubject extends SnapshotContributor, LocalSnapshotContributor {
    /**
     * @return the tick the state is at, between two ticks
     */
    int getTick();

    /**
     * @return the content whose registries the type references of the state name
     */
    @NotNull TypeResolver getTypes();

    /**
     * @return the number of players the player references of the state name
     */
    int getPlayerCount();

    /**
     * Returns the player of a slot index.
     *
     * @param index the player slot index, {@code 0} up to {@link #getPlayerCount()} minus one
     * @return the player
     */
    @NotNull Player getPlayer(int index);

    /**
     * Computes the state hash of the state.
     *
     * @return the state hash
     */
    long computeStateHash();

    /**
     * Writes the local values of this part into the local section of a state snapshot.
     *
     * @param writer the writer of the snapshot
     * @implSpec Writes nothing.
     */
    @Override
    default void writeLocalSnapshot(@NotNull StateSnapshotWriter writer) {
    }

    /**
     * Reads the local values of this part back from the local section of a state snapshot, replacing the current values.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the local section ends early or its values do not fit this part
     * @implSpec Reads nothing.
     */
    @Override
    default void readLocalSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
    }

    /**
     * Brings the local state, which the state hash and the state snapshot leave out and a read of a snapshot leaves as it is, in line with the
     * shared state that a restore just read from a snapshot without checking it ({@link StateSnapshotBuffer#restore(SnapshotSubject, boolean)}).
     *
     * @implSpec Does nothing.
     */
    default void rebuildLocalState() {
    }

    /**
     * Brings the local state in line with the shared state as {@link #rebuildLocalState()} does, for a restore that checked the read state against
     * the captured state hash ({@link StateSnapshot#restore}, {@link StateSnapshotBuffer#restore(SnapshotSubject, boolean)}), and checks that the
     * state hash is still the captured one afterwards.
     *
     * @param capturedHash the state hash of the captured game, which the read state has
     * @throws IllegalStateException if bringing the local state in line changed the state hash
     * @implSpec Calls {@link #rebuildLocalState()}, then compares the state hash ({@link #computeStateHash()}) with the captured one.
     */
    default void rebuildLocalState(long capturedHash) {
        this.rebuildLocalState();

        long rebuiltHash = this.computeStateHash();

        if (rebuiltHash != capturedHash) {
            throw Exceptions.newIllegalStateException("Bringing the local state in line changed the state hash from {0} to {1}.",
                                                      Long.toHexString(capturedHash), Long.toHexString(rebuiltHash));
        }
    }
}
