package org.fogofwarlabs.sc4j.engine.client.render.upload;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Follows one upload of an {@link UploadService} ({@link UploadService#submit}) from its queue through its preparation and commit to its
 * published result. Its methods are safe on any thread; the result is published on the render thread.
 *
 * @param <T> the type of the committed resource
 */
public final class PendingUpload<T extends GpuResource> {
    private final @NotNull UploadService service;
    private final @NotNull GpuPreparation<T> preparation;
    private final long estimatedBytes;

    /**
     * The fields below are guarded by the service's lock.
     */
    @NotNull UploadPriority priority;
    @NotNull UploadState state;
    boolean urgent;
    boolean claimed;
    boolean cancelRequested;
    long reservedBytes;

    @Nullable GpuPrepared<T> prepared;
    @Nullable UploadPrepareContext context;

    @Nullable GpuResource committed;
    @Nullable IOException commitFailure;

    @Nullable T result;
    @Nullable IOException failure;

    /**
     * Creates a {@link PendingUpload} instance of a queued upload.
     *
     * @param service     the service of the upload
     * @param preparation the preparation of the upload
     * @param priority    the priority of the upload
     */
    PendingUpload(@NotNull UploadService service, @NotNull GpuPreparation<T> preparation, @NotNull UploadPriority priority) {
        this.service        = service;
        this.preparation    = preparation;
        this.estimatedBytes = Math.max(0, preparation.getEstimatedBytes());

        this.priority        = priority;
        this.state           = UploadState.QUEUED;
        this.urgent          = false;
        this.claimed         = false;
        this.cancelRequested = false;
        this.reservedBytes   = 0;

        this.prepared = null;
        this.context  = null;

        this.committed     = null;
        this.commitFailure = null;

        this.result  = null;
        this.failure = null;
    }

    /**
     * @return where the upload is
     */
    public @NotNull UploadState getState() {
        synchronized (this.service.lock) {
            return this.state;
        }
    }

    /**
     * Returns whether nothing of the upload is left to commit: its commit ran, although its result may still wait for the fence, or the upload
     * is finished.
     *
     * @return {@code true} if the commit ran or the upload is finished, {@code false} otherwise
     */
    public boolean isCommitEnded() {
        synchronized (this.service.lock) {
            return this.state.isFinished() || this.committed != null || this.commitFailure != null;
        }
    }

    /**
     * @return the priority of the upload
     */
    public @NotNull UploadPriority getPriority() {
        synchronized (this.service.lock) {
            return this.priority;
        }
    }

    /**
     * Returns the bytes the committed resource holds on the device: the result's once committed, the prepared upload's once prepared, else the
     * preparation's estimate.
     *
     * @return the bytes on the device, or the estimate
     */
    public long getDeviceBytes() {
        synchronized (this.service.lock) {
            T current = this.result;
            GpuPrepared<T> currentPrepared = this.prepared;

            if (current != null) {
                return current.getDeviceBytes();
            }

            return currentPrepared != null ? currentPrepared.getDeviceBytes() : this.estimatedBytes;
        }
    }

    /**
     * @return the service of the upload
     */
    @NotNull UploadService getService() {
        return this.service;
    }

    /**
     * @return the preparation of the upload
     */
    @NotNull GpuPreparation<T> getPreparation() {
        return this.preparation;
    }

    /**
     * @return the bytes the preparation expects to stage, at least {@code 0}
     */
    long getEstimatedBytes() {
        return this.estimatedBytes;
    }


    /**
     * Finds the published result.
     *
     * @return the committed resource, owned by the submitter, or {@code null} if the upload is not committed
     */
    public @Nullable T findResult() {
        synchronized (this.service.lock) {
            return this.state == UploadState.COMMITTED ? this.result : null;
        }
    }

    /**
     * Finds the failure of the upload.
     *
     * @return the failure of the preparation or commit, or {@code null} if the upload did not fail
     */
    public @Nullable IOException findFailure() {
        synchronized (this.service.lock) {
            return this.failure;
        }
    }

    /**
     * Waits until the upload is committed and published, failed or cancelled, keeping the caller's interrupt flag. The render thread publishes
     * the results ({@link UploadService#commitOnRenderThread}); it commits an upload of its own with {@link UploadService#commitNow}, not with
     * this method.
     *
     * @return the committed resource, owned by the submitter
     * @throws IOException           if the preparation or the commit failed
     * @throws IllegalStateException if the upload was cancelled
     */
    public @NotNull T await() throws IOException {
        return this.service.await(this);
    }

    /**
     * Raises the priority of the upload; a lower priority than the upload's leaves it as it is.
     *
     * @param priority the priority
     */
    public void raise(@NotNull UploadPriority priority) {
        this.service.raise(this, priority);
    }

    /**
     * Cancels the upload: a queued or prepared upload ends at once and frees its staging memory, a running preparation or commit ends as
     * cancelled and closes what it made. A committed or failed upload stays as it is.
     */
    public void cancel() {
        this.service.cancel(this);
    }
}
