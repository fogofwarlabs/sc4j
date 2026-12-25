package org.fogofwarlabs.sc4j.engine.client.render.upload;

import org.fogofwarlabs.sc4j.base.work.DirectWorkService;
import org.fogofwarlabs.sc4j.base.work.WorkService;
import org.fogofwarlabs.sc4j.base.work.WorkSettings;
import org.fogofwarlabs.sc4j.engine.client.render.GraphicsDevice;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.foreign.MemorySegment;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

/**
 * Tests that the upload service prepares in the background, commits on the commit thread or the render thread, commits a finished preparation
 * without waiting, keeps the staged bytes under its limit, drops the shared values of a preparation at its end, and frees the staging of
 * cancelled and failed uploads.
 */
final class UploadServiceTest {
    private static final int MAXIMUM_ARRAY_LAYERS = 2048;
    private static final long SECOND_NANOSECONDS = Duration.ofSeconds(1).toNanos();
    private static final long WAIT_MILLISECONDS = 10_000;

    private static final long SMALL_BYTES = 60;
    private static final long LIMIT_BYTES = 100;
    private static final long LARGE_BYTES = 500;

    /**
     * Records the thread of its commit.
     */
    private static final class FakeResource implements GpuResource {
        private final long bytes;
        private final @NotNull String commitThread;

        private FakeResource(long bytes, @NotNull String commitThread) {
            this.bytes        = bytes;
            this.commitThread = commitThread;
        }

        @Override
        public long getDeviceBytes() {
            return this.bytes;
        }

        @Override
        public void close() {
            // Nothing to free.
        }
    }

    /**
     * Stages a number of bytes, records the thread of its preparation, the staged bytes of the service at its start, its context and its staging
     * memory, and fails after staging if asked.
     */
    private static final class FakePreparation implements GpuPreparation<FakeResource> {
        private final long bytes;
        private final @Nullable IOException failure;

        private volatile @Nullable UploadService service;
        private volatile @Nullable String prepareThread;
        private volatile long stagedAtStart;
        private volatile @Nullable PrepareContext context;
        private volatile @Nullable MemorySegment staging;
        private final @NotNull AtomicInteger closedCount;

        private FakePreparation(long bytes, @Nullable IOException failure) {
            this.bytes   = bytes;
            this.failure = failure;

            this.stagedAtStart = -1;
            this.closedCount   = new AtomicInteger();
        }

        private static @NotNull FakePreparation of(long bytes) {
            return new FakePreparation(bytes, null);
        }

        @Override
        public long getEstimatedBytes() {
            return this.bytes;
        }

        @Override
        public @NotNull GpuPrepared<FakeResource> prepare(@NotNull PrepareContext context) throws IOException {
            UploadService known = this.service;

            this.prepareThread = Thread.currentThread().getName();
            this.stagedAtStart = known != null ? known.getStatistics().getStagedBytes() : -1;

            this.context = context;
            this.staging = context.allocateStaging(this.bytes);

            if (this.failure != null) {
                throw this.failure;
            }

            return new GpuPrepared<>() {
                @Override
                public long getStagedBytes() {
                    return FakePreparation.this.bytes;
                }

                @Override
                public @NotNull FakeResource commit(@NotNull GraphicsDevice device) {
                    return new FakeResource(FakePreparation.this.bytes, Thread.currentThread().getName());
                }

                @Override
                public void close() {
                    FakePreparation.this.closedCount.incrementAndGet();
                }
            };
        }
    }


    private static boolean isStagingAlive(@NotNull FakePreparation preparation) {
        MemorySegment staging = preparation.staging;

        return staging != null && staging.scope().isAlive();
    }

    private static void awaitTrue(@NotNull BooleanSupplier condition) throws InterruptedException {
        long deadline = System.currentTimeMillis() + WAIT_MILLISECONDS;

        while (!condition.getAsBoolean()) {
            Assertions.assertTrue(System.currentTimeMillis() < deadline, "the condition did not hold in time");

            Thread.sleep(1);
        }
    }

    @Test
    void submit_should_prepare_off_the_render_thread_and_commit_within_the_frame_budget() throws Exception {
        try (WorkService work = WorkService.create(WorkSettings.createDefault());
             UploadService uploads = UploadService.open(new RecordingGraphicsDevice(false, MAXIMUM_ARRAY_LAYERS), work.getRoot(),
                                                        UploadSettings.createDefault())) {
            FakePreparation preparation = FakePreparation.of(SMALL_BYTES);
            PendingUpload<FakeResource> upload = uploads.submit(preparation, UploadPriority.NEEDED);

            awaitTrue(() -> upload.getState() == UploadState.PREPARED);

            uploads.commitOnRenderThread(0);

            Assertions.assertEquals(UploadState.PREPARED, upload.getState(), "no commit without a budget");
            Assertions.assertTrue(uploads.commitOnRenderThread(SECOND_NANOSECONDS));
            Assertions.assertEquals(UploadState.COMMITTED, upload.getState());

            FakeResource result = upload.await();

            Assertions.assertNotEquals(Thread.currentThread().getName(), preparation.prepareThread);
            Assertions.assertEquals(Thread.currentThread().getName(), result.commitThread);
            Assertions.assertEquals(1, preparation.closedCount.get());
            Assertions.assertEquals(0, uploads.getStatistics().getStagedBytes());
            Assertions.assertEquals(1, uploads.getStatistics().getCommittedCount());
            Assertions.assertFalse(uploads.hasCommitThread());
        }
    }

    @Test
    void commit_thread_should_publish_a_batch_only_after_its_fence_is_signaled() throws Exception {
        RecordingGraphicsDevice device = new RecordingGraphicsDevice(true, MAXIMUM_ARRAY_LAYERS);
        DirectWorkService work = new DirectWorkService();
        UploadService uploads = UploadService.open(device, work.getRoot(), UploadSettings.createDefault());
        PendingUpload<FakeResource> upload = uploads.submit(FakePreparation.of(SMALL_BYTES), UploadPriority.NEEDED);

        Assertions.assertFalse(upload.isCommitEnded());

        uploads.commitOnRenderThread(0);
        awaitTrue(() -> !device.getFences().isEmpty());

        Assertions.assertTrue(uploads.hasCommitThread());
        Assertions.assertTrue(upload.isCommitEnded());
        Assertions.assertNotEquals(UploadState.COMMITTED, upload.getState());

        uploads.commitOnRenderThread(0);

        Assertions.assertNotEquals(UploadState.COMMITTED, upload.getState(), "the fence is not signaled yet");

        device.getFences().getFirst().signal();
        uploads.commitOnRenderThread(0);

        Assertions.assertEquals(UploadState.COMMITTED, upload.getState());
        Assertions.assertNotEquals(Thread.currentThread().getName(), upload.await().commitThread);

        uploads.close();
        work.close();

        Assertions.assertFalse(uploads.hasCommitThread());
        Assertions.assertTrue(device.getContexts().getFirst().isClosed());
    }

    @Test
    void commit_now_should_run_the_hook_once_and_commit_on_the_calling_thread() throws Exception {
        try (DirectWorkService work = new DirectWorkService();
             UploadService uploads = UploadService.open(new RecordingGraphicsDevice(false, MAXIMUM_ARRAY_LAYERS), work.getRoot(),
                                                        UploadSettings.createDefault())) {
            AtomicInteger hooks = new AtomicInteger();
            PendingUpload<FakeResource> upload = uploads.submit(FakePreparation.of(SMALL_BYTES), UploadPriority.PRELOAD);

            uploads.commitNow(upload, hooks::incrementAndGet);

            Assertions.assertEquals(UploadState.COMMITTED, upload.getState());
            Assertions.assertEquals(UploadPriority.NEEDED, upload.getPriority());
            Assertions.assertEquals(1, hooks.get());
            Assertions.assertEquals(Thread.currentThread().getName(), upload.await().commitThread);

            uploads.commitNow(upload, hooks::incrementAndGet);

            Assertions.assertEquals(1, hooks.get(), "a finished upload is not committed again");
        }
    }

    @Test
    void commit_if_prepared_should_commit_only_a_finished_preparation_without_waiting() throws Exception {
        UploadSettings settings = UploadSettings.builder().setStagedByteLimit(LIMIT_BYTES).build();

        try (DirectWorkService work = new DirectWorkService();
             UploadService uploads = UploadService.open(new RecordingGraphicsDevice(false, MAXIMUM_ARRAY_LAYERS), work.getRoot(), settings)) {
            AtomicInteger hooks = new AtomicInteger();
            PendingUpload<FakeResource> prepared = uploads.submit(FakePreparation.of(SMALL_BYTES), UploadPriority.NEEDED);
            PendingUpload<FakeResource> queued = uploads.submit(FakePreparation.of(SMALL_BYTES), UploadPriority.NEEDED);

            Assertions.assertFalse(uploads.commitIfPrepared(queued, hooks::incrementAndGet), "a queued upload is not waited for");
            Assertions.assertEquals(UploadState.QUEUED, queued.getState());
            Assertions.assertEquals(0, hooks.get());

            Assertions.assertTrue(uploads.commitIfPrepared(prepared, hooks::incrementAndGet));
            Assertions.assertEquals(UploadState.COMMITTED, prepared.getState());
            Assertions.assertEquals(1, hooks.get());
            Assertions.assertEquals(Thread.currentThread().getName(), prepared.await().commitThread);
            Assertions.assertTrue(uploads.commitIfPrepared(prepared, hooks::incrementAndGet));
            Assertions.assertEquals(1, hooks.get(), "a finished upload is not committed again");
        }
    }

    @Test
    void commit_if_prepared_should_publish_a_commit_of_the_commit_thread_once_its_fence_is_signaled() throws Exception {
        RecordingGraphicsDevice device = new RecordingGraphicsDevice(true, MAXIMUM_ARRAY_LAYERS);
        AtomicInteger hooks = new AtomicInteger();

        try (DirectWorkService work = new DirectWorkService();
             UploadService uploads = UploadService.open(device, work.getRoot(), UploadSettings.createDefault())) {
            PendingUpload<FakeResource> upload = uploads.submit(FakePreparation.of(SMALL_BYTES), UploadPriority.NEEDED);

            uploads.commitOnRenderThread(0);
            awaitTrue(() -> !device.getFences().isEmpty());

            Assertions.assertFalse(uploads.commitIfPrepared(upload, hooks::incrementAndGet), "the fence is not signaled yet");

            device.getFences().getFirst().signal();
            awaitTrue(() -> uploads.commitIfPrepared(upload, hooks::incrementAndGet));

            Assertions.assertEquals(UploadState.COMMITTED, upload.getState());
            Assertions.assertEquals(0, hooks.get(), "the commit thread committed it");
        }
    }

    @Test
    void staged_limit_should_hold_back_uploads_and_admit_a_larger_upload_alone() throws Exception {
        UploadSettings settings = UploadSettings.builder().setStagedByteLimit(LIMIT_BYTES).build();

        try (DirectWorkService work = new DirectWorkService();
             UploadService uploads = UploadService.open(new RecordingGraphicsDevice(false, MAXIMUM_ARRAY_LAYERS), work.getRoot(), settings)) {
            FakePreparation first = FakePreparation.of(SMALL_BYTES);
            FakePreparation second = FakePreparation.of(SMALL_BYTES);
            FakePreparation large = FakePreparation.of(LARGE_BYTES);

            second.service = uploads;
            large.service  = uploads;

            PendingUpload<FakeResource> firstUpload = uploads.submit(first, UploadPriority.NEEDED);
            PendingUpload<FakeResource> secondUpload = uploads.submit(second, UploadPriority.NEEDED);
            PendingUpload<FakeResource> largeUpload = uploads.submit(large, UploadPriority.NEEDED);

            Assertions.assertEquals(UploadState.PREPARED, firstUpload.getState());
            Assertions.assertEquals(UploadState.QUEUED, secondUpload.getState());
            Assertions.assertEquals(UploadState.QUEUED, largeUpload.getState());
            Assertions.assertEquals(SMALL_BYTES, uploads.getStatistics().getStagedBytes());

            Assertions.assertTrue(uploads.commitOnRenderThread(SECOND_NANOSECONDS));
            Assertions.assertEquals(UploadState.COMMITTED, secondUpload.getState());
            Assertions.assertEquals(UploadState.COMMITTED, largeUpload.getState());
            Assertions.assertEquals(LARGE_BYTES, large.stagedAtStart, "the large upload is prepared alone");
        }
    }

    @Test
    void urgent_commit_should_pass_the_staged_limit() throws Exception {
        UploadSettings settings = UploadSettings.builder().setStagedByteLimit(LIMIT_BYTES).build();

        try (DirectWorkService work = new DirectWorkService();
             UploadService uploads = UploadService.open(new RecordingGraphicsDevice(false, MAXIMUM_ARRAY_LAYERS), work.getRoot(), settings)) {
            PendingUpload<FakeResource> preload = uploads.submit(FakePreparation.of(SMALL_BYTES), UploadPriority.PRELOAD);
            PendingUpload<FakeResource> needed = uploads.submit(FakePreparation.of(SMALL_BYTES), UploadPriority.NEEDED);

            Assertions.assertEquals(UploadState.QUEUED, needed.getState());

            uploads.commitNow(needed, () -> {
            });

            Assertions.assertEquals(UploadState.COMMITTED, needed.getState());
            Assertions.assertEquals(UploadState.PREPARED, preload.getState());
        }
    }

    @Test
    void cancel_and_failure_should_free_staging_and_await_should_rethrow() throws Exception {
        UploadSettings settings = UploadSettings.builder().setStagedByteLimit(LIMIT_BYTES).build();

        try (DirectWorkService work = new DirectWorkService();
             UploadService uploads = UploadService.open(new RecordingGraphicsDevice(false, MAXIMUM_ARRAY_LAYERS), work.getRoot(), settings)) {
            FakePreparation failing = new FakePreparation(SMALL_BYTES, new IOException("broken"));
            PendingUpload<FakeResource> failed = uploads.submit(failing, UploadPriority.NEEDED);

            Assertions.assertEquals(UploadState.FAILED, failed.getState());
            Assertions.assertNotNull(failing.staging);
            Assertions.assertFalse(isStagingAlive(failing), "a failed preparation frees its staging memory");
            Assertions.assertNotNull(failed.findFailure());
            Assertions.assertThrows(IOException.class, failed::await);
            Assertions.assertEquals(1, uploads.getStatistics().getFailedCount());

            FakePreparation prepared = FakePreparation.of(SMALL_BYTES);
            PendingUpload<FakeResource> preparedUpload = uploads.submit(prepared, UploadPriority.NEEDED);
            PendingUpload<FakeResource> queued = uploads.submit(FakePreparation.of(SMALL_BYTES), UploadPriority.NEEDED);

            Assertions.assertTrue(isStagingAlive(prepared));

            queued.cancel();
            preparedUpload.cancel();

            Assertions.assertFalse(isStagingAlive(prepared), "a cancelled upload frees its staging memory");

            Assertions.assertEquals(UploadState.CANCELLED, queued.getState());
            Assertions.assertEquals(UploadState.CANCELLED, preparedUpload.getState());
            Assertions.assertEquals(1, prepared.closedCount.get());
            Assertions.assertEquals(0, uploads.getStatistics().getStagedBytes());
            Assertions.assertThrows(IllegalStateException.class, queued::await);
            Assertions.assertTrue(uploads.isIdle());
        }
    }

    @Test
    void preparation_end_should_drop_the_shared_values_and_keep_the_staging_until_the_commit() throws Exception {
        try (DirectWorkService work = new DirectWorkService();
             UploadService uploads = UploadService.open(new RecordingGraphicsDevice(false, MAXIMUM_ARRAY_LAYERS), work.getRoot(),
                                                        UploadSettings.createDefault())) {
            FakePreparation preparation = FakePreparation.of(SMALL_BYTES);
            PendingUpload<FakeResource> upload = uploads.submit(preparation, UploadPriority.NEEDED);
            PrepareContext context = preparation.context;

            Assertions.assertEquals(UploadState.PREPARED, upload.getState());
            Assertions.assertNotNull(context);
            Assertions.assertThrows(IllegalStateException.class, () -> context.getShared("file", Object::new));
            Assertions.assertTrue(isStagingAlive(preparation));

            Assertions.assertTrue(uploads.commitOnRenderThread(SECOND_NANOSECONDS));
            Assertions.assertFalse(isStagingAlive(preparation));
        }
    }

    @Test
    void close_should_cancel_waiting_uploads_and_refuse_new_ones() {
        UploadSettings settings = UploadSettings.builder().setStagedByteLimit(LIMIT_BYTES).build();
        DirectWorkService work = new DirectWorkService();
        UploadService uploads = UploadService.open(new RecordingGraphicsDevice(false, MAXIMUM_ARRAY_LAYERS), work.getRoot(), settings);
        FakePreparation prepared = FakePreparation.of(SMALL_BYTES);
        PendingUpload<FakeResource> preparedUpload = uploads.submit(prepared, UploadPriority.NEEDED);
        PendingUpload<FakeResource> queued = uploads.submit(FakePreparation.of(SMALL_BYTES), UploadPriority.NEEDED);

        uploads.close();
        work.close();

        Assertions.assertEquals(UploadState.CANCELLED, preparedUpload.getState());
        Assertions.assertEquals(UploadState.CANCELLED, queued.getState());
        Assertions.assertEquals(1, prepared.closedCount.get());
        Assertions.assertThrows(IllegalStateException.class, () -> uploads.submit(FakePreparation.of(SMALL_BYTES), UploadPriority.NEEDED));
    }
}
