package org.fogofwarlabs.sc4j.engine.client.render.residency;

import org.fogofwarlabs.sc4j.engine.client.render.upload.GpuPreparation;
import org.fogofwarlabs.sc4j.engine.client.render.upload.GpuResource;
import org.fogofwarlabs.sc4j.engine.client.render.upload.PendingUpload;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds one thing a {@link ResidencyPool} tracks: a sprite sheet ({@link ResidentSheet}) or another GPU resource ({@link ResidentResource}).
 * The drawer keeps the entry as its handle, so finding what it draws takes no lookup. An entry is used on the render thread.
 */
public abstract sealed class ResidentEntry permits ResidentSheet, ResidentResource {
    /**
     * The last used frame of an entry that was never used.
     */
    static final long NEVER_USED = -1;

    private final @NotNull ResidencyPool pool;

    long residentBytes;
    volatile long estimatedDeviceBytes;
    volatile boolean converted;
    long lastUsedFrame;

    /**
     * The neighbours in the pool's order of use, towards the most and the least recently used entry.
     */
    @Nullable ResidentEntry newer;
    @Nullable ResidentEntry older;
    boolean listed;

    @Nullable PendingUpload<? extends GpuResource> upload;
    boolean roomMade;
    boolean closed;

    /**
     * Creates a {@link ResidentEntry} instance of a pool that holds nothing yet.
     *
     * @param pool the pool that tracks the entry
     */
    ResidentEntry(@NotNull ResidencyPool pool) {
        this.pool = pool;

        this.residentBytes        = 0;
        this.estimatedDeviceBytes = 0;
        this.converted            = false;
        this.lastUsedFrame        = NEVER_USED;

        this.newer  = null;
        this.older  = null;
        this.listed = false;

        this.upload   = null;
        this.roomMade = false;
        this.closed   = false;
    }

    /**
     * @return the bytes the entry's resident resources hold on the device
     */
    public final long getResidentBytes() {
        return this.residentBytes;
    }

    /**
     * @return the bytes the whole entry holds on the device once resident, after the device's conversions; {@code 0} until known
     */
    public final long getEstimatedDeviceBytes() {
        return this.estimatedDeviceBytes;
    }

    /**
     * @return {@code true} if the device stores some texture of the entry in another format than its data, {@code false} otherwise or until known
     */
    public final boolean isConverted() {
        return this.converted;
    }

    /**
     * @return the frame of the entry's last acquire ({@link Residency#getFrame}), {@code -1} if it was never acquired
     */
    public final long getLastUsedFrame() {
        return this.lastUsedFrame;
    }

    /**
     * @return {@code true} if the entry holds resources on the device, {@code false} otherwise
     */
    public final boolean isResident() {
        return this.hasResources();
    }

    /**
     * @return the pool that tracks the entry
     */
    final @NotNull ResidencyPool getPool() {
        return this.pool;
    }


    /**
     * Creates a {@link GpuPreparation} instance of what the entry misses.
     *
     * @return the created {@link GpuPreparation} instance, or {@code null} if nothing is missing
     */
    abstract @Nullable GpuPreparation<? extends GpuResource> createPreparation();

    /**
     * Takes in a committed resource and updates the resident bytes.
     *
     * @param resource the committed resource of the entry's preparation, owned by the entry from now on
     */
    abstract void adopt(@NotNull GpuResource resource);

    /**
     * Closes the entry's resources; the resident bytes become {@code 0}.
     */
    abstract void release();

    /**
     * @return {@code true} if the entry holds resources on the device, {@code false} otherwise
     */
    abstract boolean hasResources();


    /**
     * Disposes resources: stops tracking the entry, cancels its pending upload and releases its resources. Closing again does nothing.
     */
    public void close() {
        this.pool.closeEntry(this);
    }
}
