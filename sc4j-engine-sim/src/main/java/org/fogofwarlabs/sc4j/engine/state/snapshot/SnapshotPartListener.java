package org.fogofwarlabs.sc4j.engine.state.snapshot;

import org.jetbrains.annotations.NotNull;

/**
 * Listens to the parts of a capture of a {@link StateSnapshotBuffer} once every part is in the capture
 * ({@link StateSnapshotBuffer#capture(SnapshotSubject, boolean, StateSnapshotBuffer, SnapshotPartListener)}), in part order, on the thread that
 * captures.
 * <p>
 * The parts of a game come in the same order at every capture, so an index names the same part each time. A listener changes nothing the
 * snapshot covers.
 */
@FunctionalInterface
public interface SnapshotPartListener {
    /**
     * Called for each part once every part is in the capture.
     *
     * @param index  the index of the part in the capture's part order
     * @param part   the part
     * @param bytes  the bytes the part took in the capture
     * @param nanos  the time the part took to write its values or to be copied, in nanoseconds by the buffer's clock, {@code 0} without clock
     * @param copied {@code true} if the part was copied from the reference capture, {@code false} if it wrote its values
     */
    void onPartWritten(int index, @NotNull SnapshotContributor part, int bytes, long nanos, boolean copied);
}
