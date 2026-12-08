package org.fogofwarlabs.sc4j.engine.timeline;

import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.jetbrains.annotations.NotNull;

/**
 * Holds what a {@link Timeline} measured of one part of the game's shared state at its captures ({@link TimelineCosts#getPartCosts()}): the
 * bytes the part took at the last capture, the running average of the time its capture took, and how many captures wrote it and how many
 * copied it from an earlier capture as its revision did not change ({@link SnapshotContributor#getSnapshotRevision()}).
 */
public final class SnapshotPartCost {
    private final @NotNull SnapshotContributor part;

    private int bytes;
    private long captureNanos;
    private long writeCount;
    private long copyCount;

    /**
     * Creates a {@link SnapshotPartCost} instance with nothing measured.
     *
     * @param part the part
     */
    SnapshotPartCost(@NotNull SnapshotContributor part) {
        this.part = part;

        this.bytes        = 0;
        this.captureNanos = TimelineCosts.UNKNOWN;
        this.writeCount   = 0L;
        this.copyCount    = 0L;
    }

    /**
     * @return the part, a contributor of the game's shared state
     */
    public @NotNull SnapshotContributor getPart() {
        return this.part;
    }

    /**
     * @return the bytes the part took at the last capture
     */
    public int getBytes() {
        return this.bytes;
    }

    /**
     * @return the average time of the part's capture in nanoseconds, a copy included, or {@link TimelineCosts#UNKNOWN}
     */
    public long getCaptureNanos() {
        return this.captureNanos;
    }

    /**
     * @return the captures at which the part wrote its values
     */
    public long getWriteCount() {
        return this.writeCount;
    }

    /**
     * @return the captures that copied the part from an earlier capture
     */
    public long getCopyCount() {
        return this.copyCount;
    }


    /**
     * Adds the measured capture of the part.
     *
     * @param bytes  the bytes the part took
     * @param nanos  the time of the part's capture in nanoseconds
     * @param copied {@code true} if the part was copied from an earlier capture, {@code false} if it wrote its values
     */
    void add(int bytes, long nanos, boolean copied) {
        this.bytes        = bytes;
        this.captureNanos = TimelineCosts.average(this.captureNanos, nanos);

        if (copied) {
            this.copyCount++;
        } else {
            this.writeCount++;
        }
    }

    /**
     * @return the part with its bytes, average capture time and write and copy counts, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        return this.part + ": " + this.bytes + " B, " + this.captureNanos + " ns, " + this.writeCount + " written, " + this.copyCount + " copied";
    }
}
