package org.fogofwarlabs.sc4j.engine.client.render.residency;

import org.fogofwarlabs.sc4j.engine.client.render.upload.GpuPreparation;
import org.fogofwarlabs.sc4j.engine.client.render.upload.GpuResource;
import org.jetbrains.annotations.NotNull;

/**
 * Makes the preparations of one GPU resource that a residency pool tracks ({@link ResidencyPool#track}): once for its first upload and again
 * after each eviction.
 *
 * @param <T> the type of the resource
 */
@FunctionalInterface
public interface GpuSource<T extends GpuResource> {
    /**
     * Creates a {@link GpuPreparation} instance of the resource.
     *
     * @return the created {@link GpuPreparation} instance
     */
    @NotNull GpuPreparation<T> createPreparation();
}
