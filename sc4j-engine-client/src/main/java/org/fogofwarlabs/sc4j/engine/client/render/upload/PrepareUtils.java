package org.fogofwarlabs.sc4j.engine.client.render.upload;

import org.fogofwarlabs.sc4j.engine.client.render.GraphicsDevice;
import org.fogofwarlabs.sc4j.engine.resource.texel.ByteContent;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.lang.foreign.MemorySegment;

/**
 * Reads the levels of the engine's standard preparations and runs a preparation on the current thread.
 */
final class PrepareUtils {
    private PrepareUtils() {
    }

    /**
     * Reads the bytes of a level: resident bytes as they are, other bytes into staging memory of the context.
     *
     * @param context the context of the preparation
     * @param content the bytes of the level
     * @return the bytes of the level
     * @throws IOException if the bytes cannot be read
     */
    static @NotNull MemorySegment readLevel(@NotNull PrepareContext context, @NotNull ByteContent content) throws IOException {
        MemorySegment resident = content.findSegment();

        if (resident != null) {
            return resident;
        }

        MemorySegment staging = context.allocateStaging(content.getByteSize());

        content.readInto(context, staging);

        return staging;
    }

    /**
     * Returns the staging bytes {@link #readLevel} allocates for a level.
     *
     * @param content the bytes of the level
     * @return the bytes of the level if they are read into staging memory, {@code 0} if they are resident
     */
    static long getStagedSize(@NotNull ByteContent content) {
        return content.findSegment() == null ? content.getByteSize() : 0;
    }

    /**
     * Prepares and commits a preparation on the current thread, without an upload service. The context and the prepared data are closed after
     * the commit.
     *
     * @param <T>         the type of the committed resource
     * @param device      the device, usable on the current thread
     * @param preparation the preparation
     * @return the committed resource, owned by the caller
     * @throws IOException if the data cannot be read or decoded
     */
    static <T extends GpuResource> @NotNull T prepareAndCommit(@NotNull GraphicsDevice device, @NotNull GpuPreparation<T> preparation) throws IOException {
        try (UploadPrepareContext context = new UploadPrepareContext(device);
             GpuPrepared<T> prepared = preparation.prepare(context)) {
            return prepared.commit(device);
        }
    }
}
