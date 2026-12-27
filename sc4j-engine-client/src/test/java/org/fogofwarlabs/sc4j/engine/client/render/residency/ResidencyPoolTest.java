package org.fogofwarlabs.sc4j.engine.client.render.residency;

import org.fogofwarlabs.sc4j.base.work.DirectWorkService;
import org.fogofwarlabs.sc4j.engine.client.render.GraphicsDevice;
import org.fogofwarlabs.sc4j.engine.client.render.TextureSampling;
import org.fogofwarlabs.sc4j.engine.client.render.image.ImageGraphicsDevice;
import org.fogofwarlabs.sc4j.engine.client.render.upload.*;
import org.fogofwarlabs.sc4j.engine.resource.graphics.*;
import org.fogofwarlabs.sc4j.engine.resource.texel.ByteContent;
import org.fogofwarlabs.sc4j.engine.resource.texel.TexelFormat;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Tests that a residency pool uploads its entries when they are acquired, waits for them or defers them as its miss action says, commits a
 * finished preparation inside the acquire, loads sheets through their sources once, remembers a bounded number of failures, gives its policy
 * the device bytes after conversion, and releases its entries when they are closed.
 */
final class ResidencyPoolTest {
    private static final int DEVICE_SIZE = 4;
    private static final long LARGE_BUDGET = 1L << 20;
    private static final long SECOND_NANOSECONDS = Duration.ofSeconds(1).toNanos();
    private static final long WAIT_SECONDS = 10;
    private static final int MAXIMUM_ARRAY_LAYERS = 2048;

    private static final int GRAY = 0xFF808080;
    private static final byte FULL_MASK = (byte) 255;

    private static final int BLOCK_SIZE = 4;
    private static final int BC3_BLOCK_BYTES = 16;
    private static final int RGBA_BYTES = 4;

    private static final @NotNull SheetTextureOptions OPTIONS = SheetTextureOptions.of(TextureSampling.NEAREST);
    private static final @NotNull RoleSet COLOR = RoleSet.of(LayerRoles.COLOR);
    private static final @NotNull RoleSet COLOR_AND_MASK = RoleSet.of(LayerRoles.COLOR, LayerRoles.TEAM_MASK);

    /**
     * A resource that holds nothing.
     */
    private static final class EmptyResource implements GpuResource {
        @Override
        public long getDeviceBytes() {
            return 0;
        }

        @Override
        public void close() {
            // Nothing to free.
        }
    }

    /**
     * Prepares at once and commits only after the test releases it, holding the thread of its commit meanwhile.
     */
    private static final class BlockingPreparation implements GpuPreparation<EmptyResource> {
        private final @NotNull CountDownLatch entered;
        private final @NotNull CountDownLatch released;

        private BlockingPreparation() {
            this.entered  = new CountDownLatch(1);
            this.released = new CountDownLatch(1);
        }

        @Override
        public long getEstimatedBytes() {
            return 0;
        }

        @Override
        public @NotNull GpuPrepared<EmptyResource> prepare(@NotNull PrepareContext context) {
            return new GpuPrepared<>() {
                @Override
                public long getStagedBytes() {
                    return 0;
                }

                @Override
                public @NotNull EmptyResource commit(@NotNull GraphicsDevice device) {
                    BlockingPreparation.this.entered.countDown();

                    try {
                        BlockingPreparation.this.released.await(WAIT_SECONDS, TimeUnit.SECONDS);
                    } catch (InterruptedException exception) {
                        Thread.currentThread().interrupt();
                    }

                    return new EmptyResource();
                }

                @Override
                public void close() {
                    // Nothing to free.
                }
            };
        }
    }


    private DirectWorkService work;
    private UploadService uploads;
    private Residency residency;

    private static @NotNull Picture createPicture() {
        return new Picture(PixelStorage.ofRgba(1, 1, new int[]{GRAY}), PixelStorage.ofAlpha(1, 1, new byte[]{FULL_MASK}), 0, 0, 0, 0, 0, 0);
    }

    private static @NotNull SpriteSheet createBlockSheet() {
        SpriteLayout layout = SpriteLayout.builder(BLOCK_SIZE, BLOCK_SIZE, BLOCK_SIZE, BLOCK_SIZE)
                                          .addFrame(new SpriteFrame(0, 0, BLOCK_SIZE, BLOCK_SIZE, 0, 0))
                                          .build();
        BlockStorage blocks = BlockStorage.of(TexelFormat.BC3, BLOCK_SIZE, BLOCK_SIZE, List.of(ByteContent.copyOf(new byte[BC3_BLOCK_BYTES])));

        return new SpriteSheet(layout, List.of(SheetLayer.of(LayerRoles.COLOR, blocks)));
    }

    @BeforeEach
    void open() {
        this.work      = new DirectWorkService();
        this.uploads   = UploadService.open(new ImageGraphicsDevice(DEVICE_SIZE, DEVICE_SIZE), this.work.getRoot(), UploadSettings.createDefault());
        this.residency = new Residency(this.uploads);
    }

    @AfterEach
    void close() {
        this.residency.close();
        this.uploads.close();
        this.work.close();
    }

    @Test
    void acquire_should_wait_by_default_and_add_missing_roles() {
        ResidencyPool pool = this.residency.createPool("sprites", ResidencyPolicies.budgeted(LARGE_BUDGET, true));
        AtomicInteger flushes = new AtomicInteger();
        SpriteSheet sheet = createPicture().getSheet();
        ResidentSheet entry = pool.trackSheet(sheet, OPTIONS);

        pool.setBeforeCommit(flushes::incrementAndGet);

        Assertions.assertSame(entry, pool.trackSheet(sheet, OPTIONS));
        Assertions.assertThrows(IllegalArgumentException.class, () -> pool.trackSheet(sheet, OPTIONS.withMaximumLevels(1)));
        Assertions.assertSame(sheet, entry.findSheet());

        this.residency.beginFrame();

        SheetTextures color = entry.acquire(COLOR);

        Assertions.assertNotNull(color);
        Assertions.assertNotNull(color.findTexture(LayerRoles.COLOR));
        Assertions.assertNull(color.findTexture(LayerRoles.TEAM_MASK));
        Assertions.assertSame(color, entry.acquire(COLOR));
        Assertions.assertEquals(1, flushes.get());
        Assertions.assertEquals(color.getDeviceBytes(), pool.getResidentBytes());

        SheetTextures both = entry.acquire(COLOR_AND_MASK);

        Assertions.assertNotNull(both);
        Assertions.assertSame(color.getTexture(LayerRoles.COLOR), both.getTexture(LayerRoles.COLOR), "a resident role is not uploaded again");
        Assertions.assertNotNull(both.findTexture(LayerRoles.TEAM_MASK));
        Assertions.assertEquals(both.getDeviceBytes(), pool.getResidentBytes());
        Assertions.assertEquals(this.residency.getFrame(), entry.getLastUsedFrame());

        this.residency.endFrame();
    }

    @Test
    void defer_should_give_nothing_while_the_frame_has_no_commit_budget() {
        ResidencyPool pool = this.residency.createPool("sprites", ResidencyPolicies.budgeted(LARGE_BUDGET, true));
        ResidentSheet entry = pool.trackSheet(createPicture().getSheet(), OPTIONS);

        pool.setMissAction(MissAction.DEFER);
        this.uploads.commitOnRenderThread(0);
        this.residency.beginFrame();

        Assertions.assertNull(entry.acquire(COLOR));
        Assertions.assertEquals(1, pool.getPendingCount());
        Assertions.assertEquals(0, pool.getProgress());

        this.residency.endFrame();
        this.uploads.commitOnRenderThread(SECOND_NANOSECONDS);
        this.residency.beginFrame();

        Assertions.assertNotNull(entry.acquire(COLOR));
        Assertions.assertEquals(0, pool.getPendingCount());
        Assertions.assertEquals(1, pool.getProgress());
        Assertions.assertNotNull(entry.acquire(COLOR_AND_MASK, MissAction.WAIT), "the argument overrides the pool's action");
    }

    @Test
    void wait_and_defer_should_commit_a_finished_preparation_inside_the_acquire() {
        ResidencyPool pool = this.residency.createPool("sprites", ResidencyPolicies.budgeted(LARGE_BUDGET, true));
        AtomicInteger flushes = new AtomicInteger();
        ResidentSheet deferred = pool.trackSheet(createPicture().getSheet(), OPTIONS);
        ResidentSheet waited = pool.trackSheet(createPicture().getSheet(), OPTIONS);

        pool.setBeforeCommit(flushes::incrementAndGet);
        deferred.request(COLOR, UploadPriority.PRELOAD);
        waited.request(COLOR, UploadPriority.PRELOAD);
        this.residency.beginFrame();

        Assertions.assertNotNull(deferred.acquire(COLOR, MissAction.DEFER));
        Assertions.assertEquals(1, flushes.get());
        Assertions.assertNotNull(waited.acquire(COLOR, MissAction.WAIT));
        Assertions.assertEquals(2, flushes.get());
        Assertions.assertEquals(0, pool.getPendingCount());
    }

    @Test
    void defer_should_commit_a_finished_preparation_inside_the_acquire_while_a_commit_thread_runs() throws Exception {
        DirectWorkService threadWork = new DirectWorkService();
        UploadService threadUploads = UploadService.open(new RecordingGraphicsDevice(true, MAXIMUM_ARRAY_LAYERS), threadWork.getRoot(),
                                                         UploadSettings.createDefault());
        Residency threadResidency = new Residency(threadUploads);
        BlockingPreparation blocker = new BlockingPreparation();

        try {
            ResidencyPool pool = threadResidency.createPool("sprites", ResidencyPolicies.budgeted(LARGE_BUDGET, true));
            AtomicInteger flushes = new AtomicInteger();
            ResidentSheet entry = pool.trackSheet(createPicture().getSheet(), OPTIONS);

            pool.setBeforeCommit(flushes::incrementAndGet);
            threadUploads.submit(blocker, UploadPriority.NEEDED);
            threadUploads.commitOnRenderThread(SECOND_NANOSECONDS);

            Assertions.assertTrue(blocker.entered.await(WAIT_SECONDS, TimeUnit.SECONDS), "the commit thread holds the first upload");
            Assertions.assertTrue(threadUploads.hasCommitThread());

            threadResidency.beginFrame();

            Assertions.assertNotNull(entry.acquire(COLOR, MissAction.DEFER), "no frame passes before the commit");
            Assertions.assertEquals(1, flushes.get());
        } finally {
            blocker.released.countDown();
            threadResidency.close();
            threadUploads.close();
            threadWork.close();
        }
    }

    @Test
    void miss_action_change_should_apply_at_the_next_acquire() {
        ResidencyPool pool = this.residency.createPool("sprites", ResidencyPolicies.budgeted(LARGE_BUDGET, true));
        ResidentSheet entry = pool.trackSheet(createPicture().getSheet(), OPTIONS);

        pool.setMissAction(MissAction.DEFER);
        this.uploads.commitOnRenderThread(0);
        this.residency.beginFrame();

        Assertions.assertNull(entry.acquire(COLOR));

        pool.setMissAction(MissAction.WAIT);

        Assertions.assertNotNull(entry.acquire(COLOR));
    }

    @Test
    void progress_should_count_each_commit_of_a_batch_before_the_batch_is_published() throws Exception {
        DirectWorkService threadWork = new DirectWorkService();
        UploadService threadUploads = UploadService.open(new RecordingGraphicsDevice(true, MAXIMUM_ARRAY_LAYERS), threadWork.getRoot(),
                                                         UploadSettings.createDefault());
        Residency threadResidency = new Residency(threadUploads);
        BlockingPreparation blocker = new BlockingPreparation();

        try {
            ResidencyPool pool = threadResidency.createPool("sprites", ResidencyPolicies.budgeted(LARGE_BUDGET, true));
            ResidentSheet first = pool.trackSheet(createPicture().getSheet(), OPTIONS);
            ResidentSheet second = pool.trackSheet(createPicture().getSheet(), OPTIONS);

            // The commit thread takes the three uploads as one batch and stops at the second.
            first.request(COLOR, UploadPriority.NEEDED);
            threadUploads.submit(blocker, UploadPriority.NEEDED);
            second.request(COLOR, UploadPriority.NEEDED);

            Assertions.assertEquals(0, pool.getProgress());

            threadUploads.commitOnRenderThread(SECOND_NANOSECONDS);

            Assertions.assertTrue(blocker.entered.await(WAIT_SECONDS, TimeUnit.SECONDS), "the commit thread holds the second upload");

            threadResidency.beginFrame();

            Assertions.assertEquals(2, pool.getPendingCount(), "no upload of the batch is published");
            Assertions.assertEquals(0.5F, pool.getProgress());
        } finally {
            blocker.released.countDown();
            threadResidency.close();
            threadUploads.close();
            threadWork.close();
        }
    }

    @Test
    void progress_should_restart_when_the_last_pending_entry_is_closed() {
        ResidencyPool pool = this.residency.createPool("sprites", ResidencyPolicies.budgeted(LARGE_BUDGET, true));
        ResidentSheet first = pool.trackSheet(createPicture().getSheet(), OPTIONS);
        ResidentSheet second = pool.trackSheet(createPicture().getSheet(), OPTIONS);
        ResidentSheet third = pool.trackSheet(createPicture().getSheet(), OPTIONS);

        first.request(COLOR, UploadPriority.PRELOAD);
        second.request(COLOR, UploadPriority.PRELOAD);
        this.residency.beginFrame();

        Assertions.assertNotNull(first.acquire(COLOR, MissAction.WAIT));
        Assertions.assertEquals(0.5F, pool.getProgress());

        second.close();
        third.request(COLOR, UploadPriority.PRELOAD);

        Assertions.assertEquals(0, pool.getProgress(), "nothing of the new uploads is finished");
    }

    @Test
    void sheet_source_should_load_the_sheet_once_in_the_preparation() {
        ResidencyPool pool = this.residency.createPool("sprites", ResidencyPolicies.budgeted(LARGE_BUDGET, true));
        SpriteSheet sheet = createPicture().getSheet();
        AtomicInteger loads = new AtomicInteger();
        SheetSource source = context -> {
            loads.incrementAndGet();

            return sheet;
        };
        ResidentSheet entry = pool.trackSheet(source, OPTIONS);

        Assertions.assertNull(entry.findSheet());
        Assertions.assertNull(entry.findLayout());

        this.residency.beginFrame();

        Assertions.assertNotNull(entry.acquire(COLOR));
        Assertions.assertSame(sheet, entry.findSheet());
        Assertions.assertTrue(entry.getEstimatedDeviceBytes() > 0);

        entry.releaseRoles(COLOR);

        Assertions.assertFalse(entry.isResident());
        Assertions.assertEquals(0, pool.getResidentBytes());
        Assertions.assertNotNull(entry.acquire(COLOR));
        Assertions.assertEquals(1, loads.get());
    }

    @Test
    void failed_upload_should_be_remembered_and_not_requested_again() {
        ResidencyPool pool = this.residency.createPool("sprites", ResidencyPolicies.budgeted(LARGE_BUDGET, true));
        AtomicInteger loads = new AtomicInteger();
        ResidentSheet entry = pool.trackSheet(context -> {
            loads.incrementAndGet();

            throw new IOException("missing sheet");
        }, OPTIONS);

        this.residency.beginFrame();

        Assertions.assertNull(entry.acquire(COLOR));
        Assertions.assertNotNull(pool.findFailure(entry));
        Assertions.assertNull(entry.acquire(COLOR));
        Assertions.assertEquals(1, loads.get());
    }

    @Test
    void failure_memory_should_forget_the_oldest_failure_first() {
        ResidencyPool pool = this.residency.createPool("sprites", ResidencyPolicies.budgeted(LARGE_BUDGET, true));
        AtomicInteger loads = new AtomicInteger();
        List<ResidentSheet> entries = new ArrayList<>();

        this.residency.beginFrame();

        for (int index = 0; index <= ResidencyPool.MAXIMUM_FAILURES; index++) {
            ResidentSheet entry = pool.trackSheet(context -> {
                loads.incrementAndGet();

                throw new IOException("missing sheet");
            }, OPTIONS);

            entry.acquire(COLOR);
            entries.add(entry);
        }

        Assertions.assertNull(pool.findFailure(entries.getFirst()), "the oldest failure is forgotten");
        Assertions.assertNotNull(pool.findFailure(entries.get(1)));
        Assertions.assertNotNull(pool.findFailure(entries.getLast()));

        entries.getFirst().acquire(COLOR);

        Assertions.assertEquals(ResidencyPool.MAXIMUM_FAILURES + 2, loads.get(), "a forgotten entry is requested again");
    }

    @Test
    void policy_should_read_the_device_bytes_after_conversion() {
        AtomicLong trackedBytes = new AtomicLong();
        AtomicBoolean trackedConverted = new AtomicBoolean();
        ResidencyPool pool = this.residency.createPool("sprites", new ResidencyPolicy() {
            @Override
            public void onTracked(@NotNull ResidencyControl control, @NotNull ResidentEntry entry) {
                trackedBytes.set(entry.getEstimatedDeviceBytes());
                trackedConverted.set(entry.isConverted());
            }

            @Override
            public void makeRoom(@NotNull ResidencyControl control, long incomingBytes) {
                // Keeps every entry.
            }

            @Override
            public void onFrameEnd(@NotNull ResidencyControl control) {
                // Keeps every entry.
            }
        });
        long decodedBytes = (long) BLOCK_SIZE * BLOCK_SIZE * RGBA_BYTES;
        ResidentSheet entry = pool.trackSheet(createBlockSheet(), OPTIONS);

        Assertions.assertTrue(trackedConverted.get(), "the device stores the blocks decoded");
        Assertions.assertEquals(decodedBytes, trackedBytes.get());

        this.residency.beginFrame();

        Assertions.assertNotNull(entry.acquire(COLOR));
        Assertions.assertEquals(decodedBytes, pool.getResidentBytes());
    }

    @Test
    void await_resident_should_throw_the_failure_of_an_entry() {
        ResidencyPool pool = this.residency.createPool("pictures", ResidencyPolicies.residentAtOpen());

        pool.trackSheet(context -> {
            throw new IOException("missing sheet");
        }, OPTIONS);

        Assertions.assertThrows(IOException.class, pool::awaitResident);
    }

    @Test
    void track_should_upload_a_resource_and_close_should_release_it() {
        ResidencyPool pool = this.residency.createPool("pictures", ResidencyPolicies.budgeted(LARGE_BUDGET, true));
        Picture picture = createPicture();
        GpuSource<UploadedTexture> source = () -> new PicturePreparation(picture, 0, TextureSampling.PICTURE);
        ResidentResource<UploadedTexture> entry = pool.track(source);

        Assertions.assertSame(entry, pool.track(source));

        this.residency.beginFrame();

        UploadedTexture texture = entry.acquire();

        Assertions.assertNotNull(texture);
        Assertions.assertEquals(texture.getDeviceBytes(), pool.getResidentBytes());

        entry.close();

        Assertions.assertEquals(0, pool.getResidentBytes());
        Assertions.assertTrue(pool.getEntries().isEmpty());
        Assertions.assertThrows(IllegalStateException.class, entry::acquire);

        pool.close();

        Assertions.assertTrue(this.residency.getPools().isEmpty());
        Assertions.assertThrows(IllegalStateException.class, () -> pool.track(source));
    }
}
