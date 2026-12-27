package org.fogofwarlabs.sc4j.engine.client.render;

import org.fogofwarlabs.sc4j.base.work.DirectWorkService;
import org.fogofwarlabs.sc4j.engine.client.render.residency.MissAction;
import org.fogofwarlabs.sc4j.engine.client.render.residency.Residency;
import org.fogofwarlabs.sc4j.engine.client.render.residency.ResidencyPolicies;
import org.fogofwarlabs.sc4j.engine.client.render.residency.ResidencyPool;
import org.fogofwarlabs.sc4j.engine.client.render.upload.UploadService;
import org.fogofwarlabs.sc4j.engine.client.render.upload.UploadSettings;
import org.jetbrains.annotations.NotNull;

/**
 * Opens a residency pool on a graphics device whose uploads run on the calling thread and whose acquires wait for the upload, so that a test
 * draws a tracked sheet or resource at its first acquire.
 */
public final class CanvasPoolScenario implements AutoCloseable {
    private static final @NotNull String POOL_NAME = "test";

    private final @NotNull DirectWorkService work;
    private final @NotNull UploadService uploads;
    private final @NotNull Residency residency;
    private final @NotNull ResidencyPool pool;

    /**
     * Creates a {@link CanvasPoolScenario} instance.
     *
     * @param device the device the pool uploads to
     */
    public CanvasPoolScenario(@NotNull GraphicsDevice device) {
        this.work      = new DirectWorkService();
        this.uploads   = UploadService.open(device, this.work.getRoot(), UploadSettings.createDefault());
        this.residency = new Residency(this.uploads);
        this.pool      = this.residency.createPool(POOL_NAME, ResidencyPolicies.budgeted(Long.MAX_VALUE, true));

        this.pool.setMissAction(MissAction.WAIT);
    }

    /**
     * @return the pool
     */
    public @NotNull ResidencyPool getPool() {
        return this.pool;
    }

    /**
     * Disposes resources: closes the residency, the upload service and the work service.
     */
    @Override
    public void close() {
        this.residency.close();
        this.uploads.close();
        this.work.close();
    }
}
