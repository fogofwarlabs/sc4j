package org.fogofwarlabs.sc4j.engine.client.render.upload;

import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Prepares the data of a {@link GpuResource} without the GPU ({@link UploadService#submit}): reads it, decodes it where the device stores
 * another format, and stages it in native memory, so that a commit only creates and writes the GPU objects.
 *
 * @param <T> the type of the committed resource
 */
public interface GpuPreparation<T extends GpuResource> {
    /**
     * Returns the bytes the preparation expects to stage, which the upload service admits against its staged byte limit
     * ({@link UploadSettings#getStagedByteLimit}).
     *
     * @return the expected staged bytes, {@code 0} if unknown
     */
    long getEstimatedBytes();

    /**
     * Prepares the data on a background thread. It makes no GPU calls; memory it allocates from the context lives until the prepared upload is
     * closed.
     *
     * @param context the context of the preparation: its reads, staging memory and the device's layouts
     * @return the prepared upload
     * @throws IOException if the data cannot be read or decoded
     */
    @NotNull GpuPrepared<T> prepare(@NotNull PrepareContext context) throws IOException;
}
