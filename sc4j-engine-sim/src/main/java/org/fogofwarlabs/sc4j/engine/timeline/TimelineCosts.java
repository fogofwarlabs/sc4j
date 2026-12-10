package org.fogofwarlabs.sc4j.engine.timeline;

import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Holds the costs a {@link Timeline} measured: the running averages of a snapshot capture, a snapshot restore and the simulation of one tick,
 * the bytes of the last capture and of the kept snapshots, the snapshot buffers it holds with their bytes, and the capture costs of each part
 * of the game's state ({@link SnapshotPartCost}). A time not measured yet is {@link #UNKNOWN}.
 * <p>
 * The averages weigh each new measurement by {@code 1/}{@value #AVERAGE_WEIGHT}.
 */
public final class TimelineCosts {
    /**
     * The value of a cost not measured yet.
     */
    public static final long UNKNOWN = -1L;
    /**
     * The weight of the running averages: a new measurement moves an average by its difference divided by this.
     */
    public static final int AVERAGE_WEIGHT = 8;

    /**
     * Moves a running average towards a new measurement.
     *
     * @param average     the average, or {@link #UNKNOWN}
     * @param measurement the measurement
     * @return the new average, the measurement itself for an average not measured yet
     */
    static long average(long average, long measurement) {
        return average == UNKNOWN ? measurement : average + (measurement - average) / AVERAGE_WEIGHT;
    }


    private final @NotNull Timeline timeline;

    private long captureNanos;
    private long restoreNanos;
    private long simulationNanos;
    private long captureCount;

    private long captureBytes;
    private long snapshotBytes;

    private int bufferCount;
    private long bufferBytes;
    private long createdBufferCount;

    private final @NotNull List<@NotNull SnapshotPartCost> partCosts;
    private final @NotNull List<@NotNull SnapshotPartCost> partCostView;

    /**
     * Creates a {@link TimelineCosts} instance with nothing measured and no snapshot kept.
     *
     * @param timeline the measured timeline
     */
    TimelineCosts(@NotNull Timeline timeline) {
        this.timeline = timeline;

        this.captureNanos    = UNKNOWN;
        this.restoreNanos    = UNKNOWN;
        this.simulationNanos = UNKNOWN;
        this.captureCount    = 0L;

        this.captureBytes  = 0L;
        this.snapshotBytes = 0L;

        this.bufferCount        = 0;
        this.bufferBytes        = 0L;
        this.createdBufferCount = 0L;

        this.partCosts    = new ArrayList<>();
        this.partCostView = Collections.unmodifiableList(this.partCosts);
    }

    /**
     * @return the ticks between two snapshots of the timeline, at least {@code 1} ({@link Timeline#getSnapshotInterval()})
     */
    public int getSnapshotInterval() {
        return this.timeline.getSnapshotInterval();
    }

    /**
     * @return the average time of a snapshot capture in nanoseconds, or {@link #UNKNOWN}
     */
    public long getCaptureNanos() {
        return this.captureNanos;
    }

    /**
     * @return the average time of a snapshot restore in nanoseconds, or {@link #UNKNOWN}
     */
    public long getRestoreNanos() {
        return this.restoreNanos;
    }

    /**
     * @return the average simulation time of one tick in nanoseconds, or {@link #UNKNOWN}
     */
    public long getSimulationNanos() {
        return this.simulationNanos;
    }

    /**
     * @return the snapshot captures measured so far
     */
    public long getCaptureCount() {
        return this.captureCount;
    }

    /**
     * @return the bytes of the last capture's values, shared state and local section, {@code 0} before the first capture
     */
    public long getCaptureBytes() {
        return this.captureBytes;
    }

    /**
     * @return the bytes of the captured values of the snapshots the timeline keeps, {@code 0} without snapshot
     */
    public long getSnapshotBytes() {
        return this.snapshotBytes;
    }

    /**
     * @return the snapshot buffers the timeline holds, kept and spare
     */
    public int getBufferCount() {
        return this.bufferCount;
    }

    /**
     * @return the bytes of the value arrays of the snapshot buffers the timeline holds, at least the bytes of its kept snapshots
     */
    public long getBufferBytes() {
        return this.bufferBytes;
    }

    /**
     * @return the snapshot buffers the timeline created so far, including dropped ones
     */
    public long getCreatedBufferCount() {
        return this.createdBufferCount;
    }

    /**
     * @return a live view of the costs of the parts of the game's shared state in capture order, empty before the first capture
     */
    public @NotNull List<@NotNull SnapshotPartCost> getPartCosts() {
        return this.partCostView;
    }


    /**
     * Adds the measured time of a snapshot capture to its average and keeps its bytes as those of the last capture.
     *
     * @param nanos the time in nanoseconds
     * @param bytes the bytes of the capture's values
     */
    void addCapture(long nanos, long bytes) {
        this.captureNanos = average(this.captureNanos, nanos);
        this.captureCount++;
        this.captureBytes = bytes;
    }

    /**
     * Adds the measured time of a snapshot restore to its average.
     *
     * @param nanos the time in nanoseconds
     */
    void addRestore(long nanos) {
        this.restoreNanos = average(this.restoreNanos, nanos);
    }

    /**
     * Adds the measured simulation time of one tick to its average.
     *
     * @param nanos the time in nanoseconds
     */
    void addSimulation(long nanos) {
        this.simulationNanos = average(this.simulationNanos, nanos);
    }

    /**
     * Adds the measured capture of one part to the part's costs; a part at an index that held another part replaces its costs.
     *
     * @param index  the index of the part in the capture's part order
     * @param part   the part
     * @param bytes  the bytes the part took in the capture
     * @param nanos  the time of the part's capture in nanoseconds
     * @param copied {@code true} if the part was copied from an earlier capture, {@code false} if it wrote its values
     */
    void addPart(int index, @NotNull SnapshotContributor part, int bytes, long nanos, boolean copied) {
        SnapshotPartCost cost = index < this.partCosts.size() ? this.partCosts.get(index) : null;

        if (cost == null || cost.getPart() != part) {
            cost = new SnapshotPartCost(part);

            if (index < this.partCosts.size()) {
                this.partCosts.set(index, cost);
            } else {
                this.partCosts.add(cost);
            }
        }

        cost.add(bytes, nanos, copied);
    }

    /**
     * Adds the bytes of a snapshot the timeline keeps.
     *
     * @param bytes the bytes of the snapshot's captured values
     */
    void addSnapshotBytes(long bytes) {
        this.snapshotBytes += bytes;
    }

    /**
     * Removes the bytes of a snapshot the timeline released.
     *
     * @param bytes the bytes of the snapshot's captured values
     */
    void removeSnapshotBytes(long bytes) {
        this.snapshotBytes -= bytes;
    }

    /**
     * Adds a snapshot buffer the timeline created.
     *
     * @param bytes the bytes of the buffer's value array
     */
    void addBuffer(long bytes) {
        this.bufferCount++;
        this.bufferBytes += bytes;
        this.createdBufferCount++;
    }

    /**
     * Adds the bytes by which a held snapshot buffer's value array grew.
     *
     * @param bytes the bytes, {@code 0} if the array did not grow
     */
    void addBufferBytes(long bytes) {
        this.bufferBytes += bytes;
    }

    /**
     * Removes a snapshot buffer the timeline dropped.
     *
     * @param bytes the bytes of the buffer's value array
     */
    void removeBuffer(long bytes) {
        this.bufferCount--;
        this.bufferBytes -= bytes;
    }
}
