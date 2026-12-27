package org.fogofwarlabs.sc4j.engine.client.render.residency;

import org.fogofwarlabs.sc4j.engine.client.render.upload.GpuPreparation;
import org.fogofwarlabs.sc4j.engine.client.render.upload.GpuResource;
import org.fogofwarlabs.sc4j.engine.client.render.upload.UploadPriority;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds one GPU resource that a {@link ResidencyPool} tracks ({@link ResidencyPool#track}), such as a palette texture, uploaded from its
 * {@link GpuSource} when it is acquired or requested and again after an eviction.
 *
 * @param <T> the type of the resource
 */
public final class ResidentResource<T extends GpuResource> extends ResidentEntry {
    private final @NotNull GpuSource<T> source;
    private @Nullable T resource;

    /**
     * Creates a {@link ResidentResource} instance that holds nothing yet.
     *
     * @param pool   the pool that tracks the entry
     * @param source the source of the resource
     */
    ResidentResource(@NotNull ResidencyPool pool, @NotNull GpuSource<T> source) {
        super(pool);

        this.source   = source;
        this.resource = null;
    }

    /**
     * @return the source of the resource
     */
    public @NotNull GpuSource<T> getSource() {
        return this.source;
    }


    /**
     * Returns the resource, uploading it if it is not resident; the pool's miss action ({@link ResidencyPool#getMissAction}) says whether the
     * call waits for the upload.
     *
     * @return the resource, owned by the pool, or {@code null} while it is not resident or after its upload failed ({@link ResidencyPool#findFailure})
     * @throws IllegalStateException if the entry or its pool is closed
     */
    public @Nullable T acquire() {
        return this.acquire(this.getPool().getMissAction());
    }

    /**
     * Returns the resource, uploading it if it is not resident.
     *
     * @param action whether the call waits for the upload ({@link MissAction#WAIT}) or gives nothing until it is committed ({@link MissAction#DEFER})
     * @return the resource, owned by the pool, or {@code null} while it is not resident or after its upload failed ({@link ResidencyPool#findFailure})
     * @throws IllegalStateException if the entry or its pool is closed
     */
    public @Nullable T acquire(@NotNull MissAction action) {
        ResidencyPool pool = this.getPool();

        pool.touch(this);

        if (this.resource == null && pool.request(this, UploadPriority.NEEDED)) {
            pool.settle(this, action);
        }

        return this.resource;
    }

    /**
     * Requests the resource ahead of its use: uploads it if it is not resident, or raises the priority of its pending upload.
     *
     * @param priority the priority of the upload
     * @throws IllegalStateException if the entry or its pool is closed
     */
    public void request(@NotNull UploadPriority priority) {
        this.getPool().request(this, priority);
    }

    /**
     * Creates a {@link GpuPreparation} instance of the resource from its source.
     *
     * @return the created {@link GpuPreparation} instance, or {@code null} if the resource is resident
     */
    @Override
    @Nullable GpuPreparation<T> createPreparation() {
        return this.resource == null ? this.source.createPreparation() : null;
    }

    /**
     * Takes in a committed resource and updates the resident bytes.
     *
     * @param resource the committed resource of the entry's preparation, owned by the entry from now on
     */
    @Override
    @SuppressWarnings("unchecked")
    void adopt(@NotNull GpuResource resource) {
        T previous = this.resource;

        if (previous != null) {
            previous.close();
        }

        this.resource             = (T) resource;
        this.residentBytes        = resource.getDeviceBytes();
        this.estimatedDeviceBytes = this.residentBytes;
    }

    /**
     * Closes the resource; the resident bytes become {@code 0}.
     */
    @Override
    void release() {
        T current = this.resource;

        if (current != null) {
            current.close();
        }

        this.resource      = null;
        this.residentBytes = 0;
    }

    /**
     * @return {@code true} if the resource is resident, {@code false} otherwise
     */
    @Override
    boolean hasResources() {
        return this.resource != null;
    }
}
