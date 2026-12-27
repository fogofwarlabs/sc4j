package org.fogofwarlabs.sc4j.engine.client.render.upload;

import org.fogofwarlabs.sc4j.engine.client.render.*;
import org.jetbrains.annotations.NotNull;

import java.lang.foreign.MemorySegment;

/**
 * Holds the staged level {@code 0} of one texture of the engine's standard preparations, committed as an {@link UploadedTexture}.
 */
final class TexturePrepared implements GpuPrepared<UploadedTexture> {
    private final @NotNull TextureLayout layout;
    private final @NotNull TextureSampling sampling;
    private final @NotNull MemorySegment texels;

    private final long stagedBytes;

    /**
     * Creates a {@link TexturePrepared} instance.
     *
     * @param layout      the layout of the texture, of one level
     * @param sampling    the sampling of the texture
     * @param texels      the texels of level {@code 0} in the stored format
     * @param stagedBytes the staging bytes the texels hold
     */
    TexturePrepared(@NotNull TextureLayout layout, @NotNull TextureSampling sampling, @NotNull MemorySegment texels, long stagedBytes) {
        this.layout   = layout;
        this.sampling = sampling;
        this.texels   = texels;

        this.stagedBytes = stagedBytes;
    }

    /**
     * @return the bytes of native memory the prepared data holds until it is closed
     */
    @Override
    public long getStagedBytes() {
        return this.stagedBytes;
    }

    /**
     * Returns the bytes the committed resource will hold on the device.
     *
     * @return the bytes in the device's stored format
     */
    @Override
    public long getDeviceBytes() {
        return this.layout.getStoredSize();
    }


    /**
     * Creates and writes the GPU objects of the resource: the texture and its level {@code 0}. A failure closes the texture.
     *
     * @param device the device to create the objects on
     * @return the committed resource, owned by the caller
     * @throws IllegalStateException if the device fails
     */
    @Override
    public @NotNull UploadedTexture commit(@NotNull GraphicsDevice device) {
        TextureSpec spec = this.layout.getSpec();
        Texture texture = device.createTexture(this.layout, this.sampling);

        try {
            texture.writeLevel(0, 0, 0, spec.getWidth(), spec.getHeight(), this.texels);
        } catch (RuntimeException exception) {
            texture.close();

            throw exception;
        }

        return new UploadedTexture(texture);
    }


    /**
     * Disposes resources: the staged texels live in the context's arena, which the upload service closes.
     */
    @Override
    public void close() {
        // Nothing of its own to free.
    }
}
