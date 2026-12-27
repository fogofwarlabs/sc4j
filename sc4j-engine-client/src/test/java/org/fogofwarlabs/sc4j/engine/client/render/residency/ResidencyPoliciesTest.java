package org.fogofwarlabs.sc4j.engine.client.render.residency;

import org.fogofwarlabs.sc4j.base.work.DirectWorkService;
import org.fogofwarlabs.sc4j.engine.client.render.TextureSampling;
import org.fogofwarlabs.sc4j.engine.client.render.image.ImageGraphicsDevice;
import org.fogofwarlabs.sc4j.engine.client.render.upload.SheetTextureOptions;
import org.fogofwarlabs.sc4j.engine.client.render.upload.UploadService;
import org.fogofwarlabs.sc4j.engine.client.render.upload.UploadSettings;
import org.fogofwarlabs.sc4j.engine.resource.graphics.LayerRoles;
import org.fogofwarlabs.sc4j.engine.resource.graphics.Picture;
import org.fogofwarlabs.sc4j.engine.resource.graphics.PixelStorage;
import org.fogofwarlabs.sc4j.engine.resource.graphics.RoleSet;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Tests that the budgeted policy evicts the least recently used entries to make room, protecting the current frame if asked, and that the
 * resident-at-open policy requests its entries when they are tracked.
 */
final class ResidencyPoliciesTest {
    private static final int DEVICE_SIZE = 4;
    private static final int GRAY = 0xFF808080;
    /**
     * The device bytes of the colour texture of one test sheet: one RGBA pixel.
     */
    private static final long SHEET_BYTES = 4;
    private static final long TWO_SHEETS = 2 * SHEET_BYTES;

    private static final @NotNull SheetTextureOptions OPTIONS = SheetTextureOptions.of(TextureSampling.NEAREST);
    private static final @NotNull RoleSet COLOR = RoleSet.of(LayerRoles.COLOR);

    private DirectWorkService work;
    private UploadService uploads;
    private Residency residency;

    private static @NotNull ResidentSheet trackSheet(@NotNull ResidencyPool pool) {
        return pool.trackSheet(new Picture(PixelStorage.ofRgba(1, 1, new int[]{GRAY})).getSheet(), OPTIONS);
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
    void budgeted_should_evict_the_least_recently_used_entry_to_make_room() {
        ResidencyPool pool = this.residency.createPool("sprites", ResidencyPolicies.budgeted(TWO_SHEETS, false));
        ResidentSheet first = trackSheet(pool);
        ResidentSheet second = trackSheet(pool);
        ResidentSheet third = trackSheet(pool);

        this.residency.beginFrame();
        first.acquire(COLOR);
        second.acquire(COLOR);
        this.residency.endFrame();

        Assertions.assertEquals(TWO_SHEETS, pool.getResidentBytes());

        this.residency.beginFrame();
        first.acquire(COLOR);

        Assertions.assertNotNull(third.acquire(COLOR));
        Assertions.assertTrue(first.isResident());
        Assertions.assertFalse(second.isResident(), "the least recently used entry is evicted");
        Assertions.assertEquals(TWO_SHEETS, pool.getResidentBytes());

        Assertions.assertNotNull(second.acquire(COLOR));
        Assertions.assertFalse(first.isResident(), "without protection an entry of the current frame is evicted too");
        Assertions.assertEquals(TWO_SHEETS, pool.getResidentBytes());
    }

    @Test
    void budgeted_should_keep_the_current_frame_when_protected() {
        ResidencyPool pool = this.residency.createPool("sprites", ResidencyPolicies.budgeted(TWO_SHEETS, true));
        ResidentSheet first = trackSheet(pool);
        ResidentSheet second = trackSheet(pool);
        ResidentSheet third = trackSheet(pool);
        ResidentSheet fourth = trackSheet(pool);

        this.residency.beginFrame();
        first.acquire(COLOR);
        second.acquire(COLOR);
        third.acquire(COLOR);
        this.residency.endFrame();

        Assertions.assertEquals(3 * SHEET_BYTES, pool.getResidentBytes(), "the current frame stays resident over the budget");

        this.residency.beginFrame();
        fourth.acquire(COLOR);

        Assertions.assertFalse(first.isResident());
        Assertions.assertFalse(second.isResident());
        Assertions.assertTrue(third.isResident());
        Assertions.assertTrue(fourth.isResident());
        Assertions.assertEquals(TWO_SHEETS, pool.getResidentBytes());
    }

    @Test
    void resident_at_open_should_request_on_track_and_await_resident_should_commit() throws IOException {
        ResidencyPool pool = this.residency.createPool("pictures", ResidencyPolicies.residentAtOpen());
        ResidentSheet first = trackSheet(pool);
        ResidentSheet second = trackSheet(pool);

        Assertions.assertEquals(2, pool.getPendingCount());
        Assertions.assertEquals(0, this.residency.getProgress());

        pool.awaitResident();

        Assertions.assertTrue(first.isResident());
        Assertions.assertTrue(second.isResident());
        Assertions.assertEquals(0, pool.getPendingCount());
        Assertions.assertEquals(1, this.residency.getProgress());
        Assertions.assertEquals(TWO_SHEETS, pool.getResidentBytes());
    }
}
