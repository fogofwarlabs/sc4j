package org.fogofwarlabs.sc4j.engine.client.render.upload;

import org.jetbrains.annotations.NotNull;

/**
 * Holds the counts of an {@link UploadService} at one moment ({@link UploadService#getStatistics}): the uploads queued, being prepared and
 * prepared, the staged bytes, the uploads committed and failed so far, and the commit time of the current frame and of all frames.
 */
public final class UploadStatistics {
    private final int queuedCount;
    private final int preparingCount;
    private final int preparedCount;
    private final long stagedBytes;

    private final long committedCount;
    private final long failedCount;

    private final long frameCommitNanoseconds;
    private final long commitNanoseconds;

    /**
     * Creates a {@link UploadStatistics} instance.
     *
     * @param queuedCount            the uploads waiting for their preparation
     * @param preparingCount         the uploads being prepared
     * @param preparedCount          the uploads prepared and not yet published
     * @param stagedBytes            the bytes admitted and staged and not yet freed
     * @param committedCount         the uploads committed and published so far
     * @param failedCount            the uploads failed so far
     * @param frameCommitNanoseconds the render-thread commit time of the current frame in nanoseconds
     * @param commitNanoseconds      the commit time of every commit so far in nanoseconds, on any thread
     */
    public UploadStatistics(int queuedCount, int preparingCount, int preparedCount, long stagedBytes,
                            long committedCount, long failedCount,
                            long frameCommitNanoseconds, long commitNanoseconds) {
        this.queuedCount    = queuedCount;
        this.preparingCount = preparingCount;
        this.preparedCount  = preparedCount;
        this.stagedBytes    = stagedBytes;

        this.committedCount = committedCount;
        this.failedCount    = failedCount;

        this.frameCommitNanoseconds = frameCommitNanoseconds;
        this.commitNanoseconds      = commitNanoseconds;
    }

    /**
     * @return the uploads waiting for their preparation
     */
    public int getQueuedCount() {
        return this.queuedCount;
    }

    /**
     * @return the uploads being prepared
     */
    public int getPreparingCount() {
        return this.preparingCount;
    }

    /**
     * @return the uploads prepared and not yet published
     */
    public int getPreparedCount() {
        return this.preparedCount;
    }

    /**
     * @return the bytes admitted and staged and not yet freed
     */
    public long getStagedBytes() {
        return this.stagedBytes;
    }

    /**
     * @return the uploads committed and published so far
     */
    public long getCommittedCount() {
        return this.committedCount;
    }

    /**
     * @return the uploads failed so far
     */
    public long getFailedCount() {
        return this.failedCount;
    }

    /**
     * @return the render-thread commit time of the current frame in nanoseconds
     */
    public long getFrameCommitNanoseconds() {
        return this.frameCommitNanoseconds;
    }

    /**
     * @return the commit time of every commit so far in nanoseconds, on any thread
     */
    public long getCommitNanoseconds() {
        return this.commitNanoseconds;
    }


    /**
     * {@return a string representation of the object}
     *
     * @implSpec Returns the counts, the staged bytes and the commit times.
     */
    @Override
    public @NotNull String toString() {
        return "queued " + this.queuedCount + ", preparing " + this.preparingCount + ", prepared " + this.preparedCount + ", staged " +
               this.stagedBytes + ", committed " + this.committedCount + ", failed " + this.failedCount + ", frame commit " +
               this.frameCommitNanoseconds + " ns, commit " + this.commitNanoseconds + " ns";
    }
}
