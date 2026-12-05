package org.fogofwarlabs.sc4j.engine.client.render.image;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.render.TextureBuffer;
import org.fogofwarlabs.sc4j.engine.client.render.TextureFormat;
import org.jetbrains.annotations.NotNull;

import java.nio.ByteBuffer;

/**
 * Holds the texel count of a {@link TextureBuffer} of an {@link ImageGraphicsDevice}; its texels are not kept.
 */
final class ImageTextureBuffer implements TextureBuffer {
    private final @NotNull TextureFormat format;

    private int texelCount;

    /**
     * Creates an empty {@link ImageTextureBuffer} instance.
     *
     * @param format the uncompressed texel format
     */
    ImageTextureBuffer(@NotNull TextureFormat format) {
        this.format = format;

        this.texelCount = 0;
    }

    /**
     * @return the texel layout
     */
    @Override
    public @NotNull TextureFormat getFormat() {
        return this.format;
    }

    /**
     * @return the number of texels written last, {@code 0} before the first write
     */
    @Override
    public int getTexelCount() {
        return this.texelCount;
    }


    /**
     * Replaces the contents: counts the texels, which are not kept.
     *
     * @param texels whole texels in the buffer's format, from the buffer's position to its limit
     * @throws IllegalArgumentException if the bytes are not whole texels
     */
    @Override
    public void write(@NotNull ByteBuffer texels) {
        if (texels.remaining() % this.format.getUnitBytes() != 0) {
            throw Exceptions.newIllegalArgumentException("{0} bytes are not whole {1} texels.", texels.remaining(), this.format);
        }

        this.texelCount = texels.remaining() / this.format.getUnitBytes();
    }


    /**
     * Disposes resources: a software buffer holds no texels. Closing again does nothing.
     */
    @Override
    public void close() {
    }
}
