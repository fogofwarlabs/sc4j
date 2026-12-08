package org.fogofwarlabs.sc4j.engine.timeline;

/**
 * Holds what a {@link Timeline} measured on this machine: the running averages of a snapshot capture, a snapshot restore and the simulation of
 * one tick, and the bytes of the snapshots it keeps, with its current snapshot interval: a timeline captures one snapshot per interval, and a
 * restore runs up to the interval less one tick more than the ticks it must run again. A time not measured yet is {@link #UNKNOWN}.
 * <p>
 * The timeline updates the costs on the game's thread; the averages weigh each new measurement by {@code 1/}{@value #AVERAGE_WEIGHT}.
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

    private static long average(long average, long measurement) {
        return average == UNKNOWN ? measurement : average + (measurement - average) / AVERAGE_WEIGHT;
    }


    private int snapshotInterval;

    private long captureNanos;
    private long restoreNanos;
    private long simulationNanos;

    private long snapshotBytes;

    /**
     * Creates a {@link TimelineCosts} instance with nothing measured and no snapshot kept.
     *
     * @param snapshotInterval the ticks between two snapshots of the timeline
     */
    TimelineCosts(int snapshotInterval) {
        this.snapshotInterval = snapshotInterval;

        this.captureNanos    = UNKNOWN;
        this.restoreNanos    = UNKNOWN;
        this.simulationNanos = UNKNOWN;

        this.snapshotBytes = 0L;
    }

    /**
     * @return the ticks between two snapshots of the timeline, at least {@code 1}
     */
    public int getSnapshotInterval() {
        return this.snapshotInterval;
    }

    /**
     * Sets the ticks between two snapshots of the timeline.
     *
     * @param snapshotInterval the ticks, at least {@code 1}
     */
    void setSnapshotInterval(int snapshotInterval) {
        this.snapshotInterval = snapshotInterval;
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
     * @return the bytes of the captured values of the snapshots the timeline keeps, {@code 0} without snapshot
     */
    public long getSnapshotBytes() {
        return this.snapshotBytes;
    }


    /**
     * Adds the measured time of a snapshot capture to its average.
     *
     * @param nanos the time in nanoseconds
     */
    void addCapture(long nanos) {
        this.captureNanos = average(this.captureNanos, nanos);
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
     * Adds the bytes of a snapshot the timeline keeps from now on.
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
}
