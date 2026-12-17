package org.fogofwarlabs.sc4j.engine.timeline;

import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.jetbrains.annotations.NotNull;

/**
 * Holds the capture costs of one part of the game's shared state measured by a {@link Timeline} ({@link TimelineCosts#getPartCosts()}): the
 * bytes of the last capture, the average capture time, the average time of the captures that wrote the part, and the counts of captures that
 * wrote or copied the part ({@link SnapshotContributor#getSnapshotRevision()}).
 */
public final class SnapshotPartCost {
    private final @NotNull SnapshotContributor part;
    private final @NotNull String name;

    private int bytes;
    private long captureNanos;
    private long writeNanos;
    private long writeCount;
    private long copyCount;

    /**
     * Creates a {@link SnapshotPartCost} instance with nothing measured.
     *
     * @param part the part
     * @param name the name of the part, for diagnostics
     */
    SnapshotPartCost(@NotNull SnapshotContributor part, @NotNull String name) {
        this.part = part;
        this.name = name;

        this.bytes        = 0;
        this.captureNanos = TimelineCosts.UNKNOWN;
        this.writeNanos   = TimelineCosts.UNKNOWN;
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
     * @return the name of the part, for diagnostics ({@link Game#getSnapshotPartName})
     */
    public @NotNull String getName() {
        return this.name;
    }

    /**
     * @return the number of bytes the part took at the last capture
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
     * @return the average time of the part's capture in nanoseconds at the captures that wrote its values, or {@link TimelineCosts#UNKNOWN}
     */
    public long getWriteNanos() {
        return this.writeNanos;
    }

    /**
     * @return the number of captures at which the part wrote its values
     */
    public long getWriteCount() {
        return this.writeCount;
    }

    /**
     * @return the number of captures that copied the part from an earlier capture
     */
    public long getCopyCount() {
        return this.copyCount;
    }


    /**
     * Adds the measured capture of the part.
     *
     * @param bytes  the number of bytes the part took
     * @param nanos  the time of the part's capture in nanoseconds
     * @param copied {@code true} if the part was copied from an earlier capture, {@code false} if it wrote its values
     */
    void add(int bytes, long nanos, boolean copied) {
        this.bytes        = bytes;
        this.captureNanos = TimelineCosts.average(this.captureNanos, nanos);

        if (copied) {
            this.copyCount++;
        } else {
            this.writeNanos = TimelineCosts.average(this.writeNanos, nanos);
            this.writeCount++;
        }
    }

    /**
     * @return the part's name with its bytes, average capture time and write and copy counts, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        return this.name + ": " + this.bytes + " B, " + this.captureNanos + " ns, " + this.writeCount + " written, " + this.copyCount + " copied";
    }
}
