package org.fogofwarlabs.sc4j.engine.state.snapshot;

import org.jetbrains.annotations.NotNull;

/**
 * Listens to the parts of a capture as the game writes them ({@link StateSnapshotWriter#writePart}), in part order.
 * <p>
 * The parts of a game come in the same order at every capture, so an index names the same part each time. A listener changes nothing the
 * snapshot covers.
 */
public interface SnapshotPartListener {
    /**
     * Called before a part writes its values or is copied from the reference capture.
     *
     * @param index the index of the part in the capture's part order
     * @param part  the part
     */
    void onPartStarted(int index, @NotNull SnapshotContributor part);

    /**
     * Called once a part is in the capture.
     *
     * @param index  the index of the part in the capture's part order
     * @param part   the part
     * @param bytes  the bytes the part took in the capture
     * @param copied {@code true} if the part was copied from the reference capture, {@code false} if it wrote its values
     */
    void onPartWritten(int index, @NotNull SnapshotContributor part, int bytes, boolean copied);
}
