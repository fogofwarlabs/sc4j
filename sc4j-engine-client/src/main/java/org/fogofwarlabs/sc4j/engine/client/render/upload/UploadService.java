package org.fogofwarlabs.sc4j.engine.client.render.upload;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.base.work.ServiceThread;
import org.fogofwarlabs.sc4j.base.work.ThreadSpec;
import org.fogofwarlabs.sc4j.base.work.WorkScope;
import org.fogofwarlabs.sc4j.engine.client.render.GpuFence;
import org.fogofwarlabs.sc4j.engine.client.render.GraphicsDevice;
import org.fogofwarlabs.sc4j.engine.client.render.SharedGraphicsContext;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * Loads GPU resources in two steps: a preparation reads, decodes and stages the data on background threads without the GPU
 * ({@link GpuPreparation}), and a commit creates and writes the GPU objects ({@link GpuPrepared#commit}). A client holds one service for its
 * device ({@link #open}).
 * <p>
 * Uploads are prepared in priority order ({@link UploadPriority}), a number at a time ({@link UploadSettings#getPrepareParallelism}), while
 * the bytes they stage stay under the staged byte limit; an upload larger than the limit is prepared alone. Where the device shares its data
 * with a loader context ({@link GraphicsDevice#createSharedContext}) and the settings allow it, a commit thread commits the prepared uploads
 * and fences each batch; {@link #commitOnRenderThread} publishes the batches whose fence is signaled. Without a commit thread, or after it
 * ended, {@link #commitOnRenderThread} commits prepared uploads on the render thread within a time budget. The commit thread starts at the
 * first render-thread call that finds work, so a service that is never used creates no context and no thread.
 * <p>
 * {@link #commitNow} commits one upload on the render thread at once, waiting for its preparation, after a hook that flushes the caller's
 * drawing; {@link #commitIfPrepared} does the same without waiting, only when the preparation finished. The service's methods are safe on any
 * thread; {@link #commitOnRenderThread}, {@link #commitNow} and {@link #commitIfPrepared} run on the render thread.
 */
public final class UploadService implements AutoCloseable {
    private static final @NotNull Logger LOGGER = Logger.of(UploadService.class);

    private static final @NotNull String SCOPE_NAME = "uploads";
    private static final @NotNull String PREPARE_LABEL = "texture-prepare";
    private static final @NotNull String COMMIT_THREAD_NAME = "texture-commit";

    private static final int MINIMUM_PREPARATIONS = 2;
    private static final int RESERVED_THREADS = 1;

    private static final long COMMIT_THREAD_WAIT_MILLISECONDS = 50;
    private static final long FENCE_WAIT_MILLISECONDS = 1;

    /**
     * Holds the uploads one commit of the commit thread made and the fence after them; without a fence the batch is published once the
     * commit thread has ended.
     */
    private static final class FencedBatch {
        private final @Nullable GpuFence fence;
        private final @NotNull List<@NotNull PendingUpload<?>> uploads;

        private FencedBatch(@Nullable GpuFence fence, @NotNull List<@NotNull PendingUpload<?>> uploads) {
            this.fence   = fence;
            this.uploads = uploads;
        }
    }

    /**
     * Opens a {@link UploadService} instance on a device. Its preparations and commit thread run in a child scope of the work, which the
     * service closes.
     *
     * @param device   the device the uploads are committed on
     * @param work     the work scope of the service's preparations and commit thread
     * @param settings the limits of the service
     * @return the opened {@link UploadService} instance, closed by the caller
     * @throws IllegalStateException if the work scope is closed
     */
    public static @NotNull UploadService open(@NotNull GraphicsDevice device, @NotNull WorkScope work, @NotNull UploadSettings settings) {
        return new UploadService(device, work.openChild(SCOPE_NAME), settings);
    }

    private static void release(@Nullable GpuPrepared<?> prepared, @Nullable UploadPrepareContext context) {
        IgnoreException.execute(
                () -> {
                    if (prepared != null) {
                        prepared.close();
                    }
                },
                () -> {
                    if (context != null) {
                        context.close();
                    }
                }
        );
    }

    private static void closeAll(@NotNull List<AutoCloseable> resources) {
        for (AutoCloseable resource : resources) {
            IgnoreException.execute(
                    resource::close
            );
        }
    }

    private static @NotNull IOException toFailure(@NotNull RuntimeException exception, @NotNull String step) {
        return Exceptions.newIOException(exception, "The upload cannot be {0}: {1}", step, exception.getMessage());
    }


    private final @NotNull GraphicsDevice device;
    private final @NotNull WorkScope scope;
    private final @NotNull UploadSettings settings;
    private final int parallelism;

    /**
     * Guards the state of the service and of its uploads.
     */
    final @NotNull Object lock;

    private final @NotNull ArrayDeque<@NotNull PendingUpload<?>> neededQueue;
    private final @NotNull ArrayDeque<@NotNull PendingUpload<?>> preloadQueue;
    private final @NotNull ArrayDeque<@NotNull PendingUpload<?>> neededPrepared;
    private final @NotNull ArrayDeque<@NotNull PendingUpload<?>> preloadPrepared;
    private final @NotNull ArrayDeque<@NotNull FencedBatch> fencedBatches;

    private int queuedCount;
    private int preparingCount;
    private int preparedCount;
    private long stagedBytes;

    private boolean dispatching;
    private boolean dispatchRequested;

    private @Nullable SharedGraphicsContext sharedContext;
    private @Nullable ServiceThread commitThread;
    private boolean commitThreadTried;
    private boolean commitThreadEndLogged;

    private long committedCount;
    private long failedCount;
    private long frameBudgetNanoseconds;
    private long frameCommitNanoseconds;
    private long commitNanoseconds;

    private boolean closed;

    private UploadService(@NotNull GraphicsDevice device, @NotNull WorkScope scope, @NotNull UploadSettings settings) {
        int laneParallelism = scope.getBackground().getParallelism();

        this.device      = device;
        this.scope       = scope;
        this.settings    = settings;
        this.parallelism = settings.getPrepareParallelism() > 0
                           ? settings.getPrepareParallelism()
                           : Math.min(laneParallelism, Math.max(MINIMUM_PREPARATIONS, laneParallelism - RESERVED_THREADS));

        this.lock = new Object();

        this.neededQueue     = new ArrayDeque<>();
        this.preloadQueue    = new ArrayDeque<>();
        this.neededPrepared  = new ArrayDeque<>();
        this.preloadPrepared = new ArrayDeque<>();
        this.fencedBatches   = new ArrayDeque<>();

        this.queuedCount    = 0;
        this.preparingCount = 0;
        this.preparedCount  = 0;
        this.stagedBytes    = 0;

        this.dispatching       = false;
        this.dispatchRequested = false;

        this.sharedContext         = null;
        this.commitThread          = null;
        this.commitThreadTried     = false;
        this.commitThreadEndLogged = false;

        this.committedCount         = 0;
        this.failedCount            = 0;
        this.frameBudgetNanoseconds = settings.getFrameCommitBudget().toNanos();
        this.frameCommitNanoseconds = 0;
        this.commitNanoseconds      = 0;

        this.closed = false;
    }

    /**
     * @return the device the uploads are committed on
     */
    public @NotNull GraphicsDevice getDevice() {
        return this.device;
    }

    /**
     * @return the limits of the service
     */
    public @NotNull UploadSettings getSettings() {
        return this.settings;
    }

    /**
     * @return the number of preparations that run at a time
     */
    public int getPrepareParallelism() {
        return this.parallelism;
    }

    /**
     * @return the counts of the service at the call
     */
    public @NotNull UploadStatistics getStatistics() {
        synchronized (this.lock) {
            return new UploadStatistics(this.queuedCount, this.preparingCount, this.preparedCount, this.stagedBytes,
                                        this.committedCount, this.failedCount,
                                        this.frameCommitNanoseconds, this.commitNanoseconds);
        }
    }

    /**
     * @return {@code true} if a commit thread commits the uploads, {@code false} if the render thread commits them
     */
    public boolean hasCommitThread() {
        synchronized (this.lock) {
            return this.isCommitThreadAlive();
        }
    }

    /**
     * @return {@code true} while the render-thread commits of the current frame took less than its budget ({@link #commitOnRenderThread}), {@code false} otherwise
     */
    public boolean hasCommitBudget() {
        synchronized (this.lock) {
            return this.frameCommitNanoseconds < this.frameBudgetNanoseconds;
        }
    }

    /**
     * @return {@code true} if no upload is queued, being prepared or waiting for its commit or publication, {@code false} otherwise
     */
    public boolean isIdle() {
        synchronized (this.lock) {
            return this.isIdleLocked();
        }
    }


    /**
     * Submits an upload: it waits in its priority's queue until a preparation thread and room under the staged byte limit are free.
     *
     * @param <T>         the type of the committed resource
     * @param preparation the preparation of the resource
     * @param priority    the priority of the upload
     * @return the pending upload
     * @throws IllegalStateException if the service is closed
     */
    public <T extends GpuResource> @NotNull PendingUpload<T> submit(@NotNull GpuPreparation<T> preparation, @NotNull UploadPriority priority) {
        PendingUpload<T> upload = new PendingUpload<>(this, preparation, priority);

        synchronized (this.lock) {
            if (this.closed) {
                throw Exceptions.newIllegalStateException("The upload service is closed.");
            }

            this.getQueue(priority).addLast(upload);
            this.queuedCount++;
        }

        this.dispatch();

        return upload;
    }

    /**
     * Starts the frame's render-thread commits on the render thread: publishes the commit thread's batches whose fence is signaled and, without
     * a commit thread, commits prepared uploads in priority order until their time reaches the budget. The budget is the frame's budget for
     * {@link #hasCommitBudget()}, and the commits of {@link #commitNow} count toward it.
     *
     * @param budgetNanoseconds the render-thread commit time of this frame in nanoseconds
     * @return {@code true} if no upload is left queued, being prepared or waiting for its commit or publication, {@code false} otherwise
     */
    public boolean commitOnRenderThread(long budgetNanoseconds) {
        this.startCommitThread();
        this.publishFenced();

        synchronized (this.lock) {
            this.frameBudgetNanoseconds = budgetNanoseconds;
            this.frameCommitNanoseconds = 0;

            this.logCommitThreadEnd();
        }

        if (!this.hasCommitThread()) {
            long started = System.nanoTime();

            while (System.nanoTime() - started < budgetNanoseconds) {
                PendingUpload<?> next;

                synchronized (this.lock) {
                    next = this.claimPrepared();
                }

                if (next == null) {
                    break;
                }

                this.commitOnThisThread(next);
            }
        }

        return this.isIdle();
    }

    /**
     * Commits an upload on the render thread at once: raises it to {@link UploadPriority#NEEDED}, admits it past the staged byte limit, waits
     * for its preparation, runs a hook that flushes the caller's drawing, and commits it. An upload the commit thread took is published once its
     * fence is signaled instead; a finished upload stays as it is. The commit counts toward the frame's budget ({@link #hasCommitBudget()}).
     *
     * @param upload       the upload of this service
     * @param beforeCommit runs on the render thread right before the commit, if this call commits
     * @throws IllegalArgumentException if the upload belongs to another service
     */
    public void commitNow(@NotNull PendingUpload<?> upload, @NotNull Runnable beforeCommit) {
        if (upload.getService() != this) {
            throw Exceptions.newIllegalArgumentException("The upload belongs to another service.");
        }

        synchronized (this.lock) {
            if (upload.state == UploadState.QUEUED) {
                this.getQueue(upload.priority).remove(upload);
                this.neededQueue.addFirst(upload);
            } else if (upload.state == UploadState.PREPARED && !upload.claimed && upload.priority != UploadPriority.NEEDED) {
                this.preloadPrepared.remove(upload);
                this.neededPrepared.addLast(upload);
            }

            upload.priority = UploadPriority.NEEDED;
            upload.urgent   = true;
        }

        this.dispatch();

        if (!this.awaitClaim(upload)) {
            return;
        }

        try {
            beforeCommit.run();
        } catch (RuntimeException exception) {
            synchronized (this.lock) {
                upload.claimed = false;
                this.neededPrepared.addFirst(upload);
            }

            throw exception;
        }

        this.commitOnThisThread(upload);
    }

    /**
     * Commits an upload on the render thread if its preparation finished, without waiting: publishes the commit thread's batches whose fence
     * is signaled, then runs a hook that flushes the caller's drawing and commits the upload if it is prepared and no thread took it. The
     * commit counts toward the frame's budget ({@link #hasCommitBudget()}).
     *
     * @param upload       the upload of this service
     * @param beforeCommit runs on the render thread right before the commit, if this call commits
     * @return {@code true} if the upload is finished, {@code false} if it is still queued, being prepared or committed by the commit thread
     * @throws IllegalArgumentException if the upload belongs to another service
     */
    public boolean commitIfPrepared(@NotNull PendingUpload<?> upload, @NotNull Runnable beforeCommit) {
        if (upload.getService() != this) {
            throw Exceptions.newIllegalArgumentException("The upload belongs to another service.");
        }

        this.publishFenced();

        synchronized (this.lock) {
            if (upload.state.isFinished()) {
                return true;
            }

            if (upload.state != UploadState.PREPARED || upload.claimed) {
                return false;
            }

            this.getPrepared(upload.priority).remove(upload);
            upload.claimed = true;
        }

        try {
            beforeCommit.run();
        } catch (RuntimeException exception) {
            synchronized (this.lock) {
                upload.claimed = false;
                this.getPrepared(upload.priority).addFirst(upload);
            }

            throw exception;
        }

        this.commitOnThisThread(upload);

        return true;
    }

    /**
     * Waits for an upload until this thread may commit it or it is finished, publishing the commit thread's batches meanwhile.
     *
     * @param upload the upload
     * @return {@code true} if this thread claimed the upload for its commit, {@code false} if the upload is finished
     */
    private boolean awaitClaim(@NotNull PendingUpload<?> upload) {
        boolean interrupted = false;

        try {
            while (true) {
                this.publishFenced();

                synchronized (this.lock) {
                    if (upload.state.isFinished()) {
                        return false;
                    }

                    if (upload.state == UploadState.PREPARED && !upload.claimed) {
                        this.getPrepared(upload.priority).remove(upload);
                        upload.claimed = true;

                        return true;
                    }

                    try {
                        // An upload the commit thread took waits for its fence, which signals without a notification.
                        this.lock.wait(upload.claimed ? FENCE_WAIT_MILLISECONDS : 0);
                    } catch (InterruptedException exception) {
                        interrupted = true;
                    }
                }
            }
        } finally {
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }

    /**
     * Waits until an upload is committed and published, failed or cancelled, keeping the caller's interrupt flag.
     *
     * @param <T>    the type of the committed resource
     * @param upload the upload of this service
     * @return the committed resource
     * @throws IOException           if the preparation or the commit failed
     * @throws IllegalStateException if the upload was cancelled
     */
    <T extends GpuResource> @NotNull T await(@NotNull PendingUpload<T> upload) throws IOException {
        boolean interrupted = false;

        try {
            synchronized (this.lock) {
                while (!upload.state.isFinished()) {
                    try {
                        this.lock.wait();
                    } catch (InterruptedException exception) {
                        interrupted = true;
                    }
                }

                T result = upload.result;
                IOException failure = upload.failure;

                if (failure != null) {
                    throw failure;
                }

                if (upload.state == UploadState.CANCELLED || result == null) {
                    throw Exceptions.newIllegalStateException("The upload was cancelled.");
                }

                return result;
            }
        } finally {
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }

    /**
     * Raises the priority of an upload; a lower priority than the upload's leaves it as it is.
     *
     * @param upload   the upload of this service
     * @param priority the priority
     */
    void raise(@NotNull PendingUpload<?> upload, @NotNull UploadPriority priority) {
        synchronized (this.lock) {
            if (priority.compareTo(upload.priority) >= 0 || upload.state.isFinished()) {
                return;
            }

            if (upload.state == UploadState.QUEUED) {
                this.getQueue(upload.priority).remove(upload);
                this.getQueue(priority).addLast(upload);
            } else if (upload.state == UploadState.PREPARED && !upload.claimed) {
                this.getPrepared(upload.priority).remove(upload);
                this.getPrepared(priority).addLast(upload);
            }

            upload.priority = priority;
        }

        this.dispatch();
    }

    /**
     * Cancels an upload: a queued or prepared upload ends at once, a running preparation or commit ends as cancelled.
     *
     * @param upload the upload of this service
     */
    void cancel(@NotNull PendingUpload<?> upload) {
        GpuPrepared<?> prepared = null;
        UploadPrepareContext context = null;

        synchronized (this.lock) {
            if (upload.state == UploadState.QUEUED) {
                this.getQueue(upload.priority).remove(upload);
                this.changeState(upload, UploadState.CANCELLED);
            } else if (upload.state == UploadState.PREPARED && !upload.claimed) {
                this.getPrepared(upload.priority).remove(upload);

                prepared = upload.prepared;
                context  = upload.context;

                this.dropStaging(upload);
                this.changeState(upload, UploadState.CANCELLED);
            } else if (!upload.state.isFinished()) {
                upload.cancelRequested = true;
            }

            this.lock.notifyAll();
        }

        release(prepared, context);
        this.dispatch();
    }

    /**
     * Starts the preparations that a thread and the staged byte limit admit, in priority order, until none is admitted. A call while another
     * runs asks it to look again, so a preparation that runs inline on the calling thread does not recurse.
     */
    private void dispatch() {
        synchronized (this.lock) {
            if (this.dispatching) {
                this.dispatchRequested = true;

                return;
            }

            this.dispatching = true;
        }

        List<PendingUpload<?>> started = new ArrayList<>();

        while (true) {
            synchronized (this.lock) {
                PendingUpload<?> next = this.findAdmitted();

                while (next != null) {
                    this.getQueue(next.priority).pollFirst();

                    next.reservedBytes = next.getEstimatedBytes();
                    this.stagedBytes += next.reservedBytes;
                    this.changeState(next, UploadState.PREPARING);
                    started.add(next);

                    next = this.findAdmitted();
                }

                if (started.isEmpty()) {
                    if (!this.dispatchRequested) {
                        this.dispatching = false;

                        return;
                    }

                    this.dispatchRequested = false;

                    continue;
                }
            }

            for (PendingUpload<?> upload : started) {
                this.startPreparation(upload);
            }

            started.clear();
        }
    }

    /**
     * Finds the next upload to prepare: the head of the needed queue, else of the preload queue, if a thread is free and it fits under the
     * staged byte limit, nothing else is staged, or a render-thread commit waits for it.
     *
     * @return the admitted upload, or {@code null} if none is admitted now
     */
    private @Nullable PendingUpload<?> findAdmitted() {
        if (this.closed || this.preparingCount >= this.parallelism) {
            return null;
        }

        PendingUpload<?> head = !this.neededQueue.isEmpty() ? this.neededQueue.peekFirst() : this.preloadQueue.peekFirst();

        if (head == null) {
            return null;
        }

        boolean fits = this.stagedBytes == 0 || this.stagedBytes + head.getEstimatedBytes() <= this.settings.getStagedByteLimit();

        return fits || head.urgent ? head : null;
    }

    private void startPreparation(@NotNull PendingUpload<?> upload) {
        try {
            this.scope.getBackground().execute(PREPARE_LABEL, () -> this.runPreparation(upload));
        } catch (IllegalStateException exception) {
            this.abandonPreparation(upload);
        }
    }

    private <T extends GpuResource> void runPreparation(@NotNull PendingUpload<T> upload) {
        UploadPrepareContext context = null;
        GpuPrepared<T> prepared = null;
        IOException failure = null;

        try {
            context  = new UploadPrepareContext(this.device);
            prepared = upload.getPreparation().prepare(context);

            context.endReads();
        } catch (IOException exception) {
            failure = exception;
        } catch (RuntimeException exception) {
            failure = toFailure(exception, "prepared");
        } finally {
            this.finishPreparation(upload, context, prepared, failure);
        }
    }

    private <T extends GpuResource> void finishPreparation(@NotNull PendingUpload<T> upload, @Nullable UploadPrepareContext context,
                                                           @Nullable GpuPrepared<T> prepared, @Nullable IOException failure) {
        boolean kept = false;

        synchronized (this.lock) {
            if (upload.cancelRequested || this.closed) {
                this.dropStaging(upload);
                this.changeState(upload, UploadState.CANCELLED);
            } else if (prepared == null || failure != null) {
                upload.failure = failure != null ? failure : Exceptions.newIOException("The upload preparation ended without a result.");

                this.dropStaging(upload);
                this.changeState(upload, UploadState.FAILED);
            } else {
                long staged = prepared.getStagedBytes();

                this.stagedBytes += staged - upload.reservedBytes;

                upload.reservedBytes = staged;
                upload.prepared      = prepared;
                upload.context       = context;

                this.changeState(upload, UploadState.PREPARED);
                this.getPrepared(upload.priority).addLast(upload);

                kept = true;
            }

            this.lock.notifyAll();
        }

        if (!kept) {
            release(prepared, context);
        }

        this.dispatch();
    }

    /**
     * Ends an admitted upload whose preparation could not start because the scope closed.
     *
     * @param upload the upload
     */
    private void abandonPreparation(@NotNull PendingUpload<?> upload) {
        synchronized (this.lock) {
            this.dropStaging(upload);
            this.changeState(upload, UploadState.CANCELLED);

            this.lock.notifyAll();
        }
    }

    /**
     * Commits a claimed upload on the calling thread, the render thread, and publishes it.
     *
     * @param upload the claimed upload
     */
    private void commitOnThisThread(@NotNull PendingUpload<?> upload) {
        GpuPrepared<?> prepared;
        UploadPrepareContext context;

        synchronized (this.lock) {
            prepared = upload.prepared;
            context  = upload.context;
        }

        long started = System.nanoTime();
        GpuResource result = null;
        IOException failure = null;

        try {
            if (prepared != null) {
                result = prepared.commit(this.device);
            }
        } catch (RuntimeException exception) {
            failure = toFailure(exception, "committed");
        } finally {
            release(prepared, context);
        }

        long elapsed = System.nanoTime() - started;
        GpuResource discarded;

        synchronized (this.lock) {
            this.dropStaging(upload);

            this.frameCommitNanoseconds += elapsed;
            this.commitNanoseconds += elapsed;

            discarded = this.publish(upload, result, failure);

            this.lock.notifyAll();
        }

        if (discarded != null) {
            discarded.close();
        }

        this.dispatch();
    }

    /**
     * Publishes a committed or failed upload: a cancelled one or one of a closed service gives its result back to be closed.
     *
     * @param upload  the upload
     * @param result  the committed resource, or {@code null} if the commit failed
     * @param failure the failure of the commit, or {@code null} if it succeeded
     * @return the result to close, or {@code null} if the upload keeps it
     */
    private @Nullable GpuResource publish(@NotNull PendingUpload<?> upload, @Nullable GpuResource result, @Nullable IOException failure) {
        upload.claimed       = false;
        upload.committed     = null;
        upload.commitFailure = null;

        if (upload.cancelRequested || this.closed) {
            this.changeState(upload, UploadState.CANCELLED);

            return result;
        }

        if (result == null) {
            upload.failure = failure != null ? failure : Exceptions.newIOException("The upload commit ended without a result.");

            this.changeState(upload, UploadState.FAILED);

            return null;
        }

        this.setResult(upload, result);
        this.changeState(upload, UploadState.COMMITTED);

        return null;
    }

    @SuppressWarnings("unchecked")
    private <T extends GpuResource> void setResult(@NotNull PendingUpload<T> upload, @NotNull GpuResource result) {
        upload.result = (T) result;
    }

    /**
     * Publishes the commit thread's batches whose fence is signaled, in their order, on the render thread.
     */
    private void publishFenced() {
        List<AutoCloseable> closed = null;

        synchronized (this.lock) {
            while (!this.fencedBatches.isEmpty()) {
                FencedBatch batch = this.fencedBatches.peekFirst();
                GpuFence fence = batch.fence;

                if (fence != null ? !fence.isSignaled() : this.isCommitThreadAlive()) {
                    break;
                }

                this.fencedBatches.pollFirst();

                if (closed == null) {
                    closed = new ArrayList<>();
                }

                if (fence != null) {
                    closed.add(fence);
                }

                for (PendingUpload<?> upload : batch.uploads) {
                    GpuResource discarded = this.publish(upload, upload.committed, upload.commitFailure);

                    if (discarded != null) {
                        closed.add(discarded);
                    }
                }
            }

            if (closed != null) {
                this.lock.notifyAll();
            }
        }

        if (closed != null) {
            closeAll(closed);
        }
    }

    /**
     * Starts the commit thread on the render thread at the first call that finds work, if the settings allow it and the device has a shared
     * context; a failure leaves the commits on the render thread.
     */
    private void startCommitThread() {
        synchronized (this.lock) {
            if (this.commitThreadTried || !this.settings.isSharedContextUsed() || this.closed || this.isIdleLocked()) {
                return;
            }

            this.commitThreadTried = true;
        }

        SharedGraphicsContext context;

        try {
            context = this.device.createSharedContext();
        } catch (RuntimeException exception) {
            LOGGER.warning("No shared context for the texture commit thread; the render thread commits the uploads: {0}", exception.getMessage());

            return;
        }

        if (context == null) {
            return;
        }

        try {
            synchronized (this.lock) {
                this.sharedContext = context;
                this.commitThread  = this.scope.startThread(ThreadSpec.named(COMMIT_THREAD_NAME).withBinding(context), () -> this.runCommits(context));
            }
        } catch (IllegalStateException exception) {
            synchronized (this.lock) {
                this.sharedContext = null;
            }

            context.close();
        }
    }

    /**
     * Runs the commit thread, on which the work service attached the shared context: commits the prepared uploads in batches and fences each
     * batch, until the service closes or the thread's stop is requested. Uploads it took and did not commit go back to the render thread.
     *
     * @param context the shared context of the thread
     */
    private void runCommits(@NotNull SharedGraphicsContext context) {
        GraphicsDevice target = context.getDevice();
        List<PendingUpload<?>> batch = new ArrayList<>();

        try {
            while (this.takeBatch(batch)) {
                for (PendingUpload<?> upload : batch) {
                    this.commitOnCommitThread(upload, target);
                }

                GpuFence fence = target.insertFence();

                synchronized (this.lock) {
                    this.fencedBatches.addLast(new FencedBatch(fence, List.copyOf(batch)));
                }

                batch.clear();
                this.dispatch();
            }
        } finally {
            this.returnBatch(batch);
        }
    }

    /**
     * Waits for prepared uploads on the commit thread and takes all of them, needed first.
     *
     * @param batch receives the taken uploads
     * @return {@code true} if uploads were taken, {@code false} if the thread ends
     */
    private boolean takeBatch(@NotNull List<@NotNull PendingUpload<?>> batch) {
        synchronized (this.lock) {
            while (!this.closed && !this.isCommitStopRequested() && this.neededPrepared.isEmpty() && this.preloadPrepared.isEmpty()) {
                try {
                    this.lock.wait(COMMIT_THREAD_WAIT_MILLISECONDS);
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();

                    return false;
                }
            }

            if (this.closed || this.isCommitStopRequested()) {
                return false;
            }

            PendingUpload<?> next = this.claimPrepared();

            while (next != null) {
                batch.add(next);
                next = this.claimPrepared();
            }

            return true;
        }
    }

    private void commitOnCommitThread(@NotNull PendingUpload<?> upload, @NotNull GraphicsDevice target) {
        GpuPrepared<?> prepared;
        UploadPrepareContext context;

        synchronized (this.lock) {
            prepared = upload.prepared;
            context  = upload.context;
        }

        long started = System.nanoTime();
        GpuResource result = null;
        IOException failure = null;

        try {
            if (prepared != null) {
                result = prepared.commit(target);
            }
        } catch (RuntimeException exception) {
            failure = toFailure(exception, "committed");
        } finally {
            release(prepared, context);
        }

        synchronized (this.lock) {
            this.dropStaging(upload);

            this.commitNanoseconds += System.nanoTime() - started;

            upload.committed     = result;
            upload.commitFailure = failure;
        }
    }

    /**
     * Gives the uploads of an unfinished batch back when the commit thread ends: committed ones wait for the thread's end to be published,
     * the others go back to the front of the prepared uploads.
     *
     * @param batch the uploads the thread took and did not fence
     */
    private void returnBatch(@NotNull List<@NotNull PendingUpload<?>> batch) {
        if (batch.isEmpty()) {
            return;
        }

        synchronized (this.lock) {
            List<PendingUpload<?>> committed = new ArrayList<>();

            for (int index = batch.size() - 1; index >= 0; index--) {
                PendingUpload<?> upload = batch.get(index);

                if (upload.committed != null || upload.commitFailure != null) {
                    committed.addFirst(upload);
                } else {
                    upload.claimed = false;
                    this.getPrepared(upload.priority).addFirst(upload);
                }
            }

            if (!committed.isEmpty()) {
                this.fencedBatches.addLast(new FencedBatch(null, committed));
            }

            this.lock.notifyAll();
        }
    }

    /**
     * Takes the next prepared upload that no thread took, needed first.
     *
     * @return the claimed upload, or {@code null} if none is prepared
     */
    private @Nullable PendingUpload<?> claimPrepared() {
        PendingUpload<?> next = this.neededPrepared.pollFirst();

        if (next == null) {
            next = this.preloadPrepared.pollFirst();
        }

        if (next != null) {
            next.claimed = true;
        }

        return next;
    }

    private void dropStaging(@NotNull PendingUpload<?> upload) {
        this.stagedBytes -= upload.reservedBytes;

        upload.reservedBytes = 0;
        upload.prepared      = null;
        upload.context       = null;
    }

    private void changeState(@NotNull PendingUpload<?> upload, @NotNull UploadState state) {
        this.countState(upload.state, -1);
        this.countState(state, 1);

        upload.state = state;

        if (state == UploadState.COMMITTED) {
            this.committedCount++;
        } else if (state == UploadState.FAILED) {
            this.failedCount++;
        }
    }

    private void countState(@NotNull UploadState state, int change) {
        switch (state) {
            case QUEUED -> this.queuedCount += change;
            case PREPARING -> this.preparingCount += change;
            case PREPARED -> this.preparedCount += change;
            default -> {
            }
        }
    }

    private @NotNull ArrayDeque<@NotNull PendingUpload<?>> getQueue(@NotNull UploadPriority priority) {
        return priority == UploadPriority.NEEDED ? this.neededQueue : this.preloadQueue;
    }

    private @NotNull ArrayDeque<@NotNull PendingUpload<?>> getPrepared(@NotNull UploadPriority priority) {
        return priority == UploadPriority.NEEDED ? this.neededPrepared : this.preloadPrepared;
    }

    private boolean isIdleLocked() {
        return this.queuedCount == 0 && this.preparingCount == 0 && this.preparedCount == 0;
    }

    private boolean isCommitThreadAlive() {
        ServiceThread thread = this.commitThread;

        return thread != null && thread.isAlive();
    }

    private boolean isCommitStopRequested() {
        ServiceThread thread = this.commitThread;

        return thread != null && thread.isStopRequested();
    }

    private void logCommitThreadEnd() {
        if (this.commitThread != null && !this.isCommitThreadAlive() && !this.closed && !this.commitThreadEndLogged) {
            this.commitThreadEndLogged = true;

            LOGGER.warning("The texture commit thread ended; the render thread commits the uploads.");
        }
    }


    /**
     * Disposes resources: cancels the queued and prepared uploads and frees their staging memory, closes the service's work scope, which waits
     * for running preparations up to its stop timeout and stops and joins the commit thread, then closes the results committed and not
     * published and the shared context. Closing again does nothing.
     */
    @Override
    public void close() {
        List<AutoCloseable> closed = new ArrayList<>();

        synchronized (this.lock) {
            if (this.closed) {
                return;
            }

            this.closed = true;

            this.cancelWaiting(closed);
            this.lock.notifyAll();
        }

        closeAll(closed);
        closed.clear();

        this.scope.close();

        SharedGraphicsContext context;

        synchronized (this.lock) {
            this.cancelWaiting(closed);

            for (FencedBatch batch : this.fencedBatches) {
                if (batch.fence != null) {
                    closed.add(batch.fence);
                }

                for (PendingUpload<?> upload : batch.uploads) {
                    GpuResource discarded = this.publish(upload, upload.committed, upload.commitFailure);

                    if (discarded != null) {
                        closed.add(discarded);
                    }
                }
            }

            this.fencedBatches.clear();
            this.lock.notifyAll();

            context            = this.sharedContext;
            this.sharedContext = null;
        }

        closeAll(closed);

        if (context != null) {
            context.close();
        }
    }

    /**
     * Cancels the queued uploads and the prepared uploads no thread took, collecting what they hold.
     *
     * @param closed receives the prepared data and contexts to close
     */
    private void cancelWaiting(@NotNull List<AutoCloseable> closed) {
        for (ArrayDeque<PendingUpload<?>> queue : List.of(this.neededQueue, this.preloadQueue)) {
            for (PendingUpload<?> upload : queue) {
                this.changeState(upload, UploadState.CANCELLED);
            }

            queue.clear();
        }

        for (ArrayDeque<PendingUpload<?>> prepared : List.of(this.neededPrepared, this.preloadPrepared)) {
            for (PendingUpload<?> upload : prepared) {
                GpuPrepared<?> data = upload.prepared;
                UploadPrepareContext context = upload.context;

                if (data != null) {
                    closed.add(data);
                }

                if (context != null) {
                    closed.add(context);
                }

                this.dropStaging(upload);
                this.changeState(upload, UploadState.CANCELLED);
            }

            prepared.clear();
        }
    }
}
