package org.fogofwarlabs.sc4j.engine.client.render.upload;

/**
 * Names where a {@link PendingUpload} is.
 */
public enum UploadState {
    /**
     * Waiting for a preparation thread or for room under the staged byte limit.
     */
    QUEUED,
    /**
     * Being prepared on a background thread.
     */
    PREPARING,
    /**
     * Prepared and waiting for its commit, or committed and waiting for its fence.
     */
    PREPARED,
    /**
     * Committed and published: its result is usable on the render thread.
     */
    COMMITTED,
    /**
     * Its preparation or commit failed.
     */
    FAILED,
    /**
     * Cancelled before its result was published.
     */
    CANCELLED;

    /**
     * @return {@code true} if the upload is committed, failed or cancelled, {@code false} otherwise
     */
    public boolean isFinished() {
        return this == COMMITTED || this == FAILED || this == CANCELLED;
    }
}
