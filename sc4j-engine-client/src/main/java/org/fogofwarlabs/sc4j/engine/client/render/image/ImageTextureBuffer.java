package org.fogofwarlabs.sc4j.engine.client.render.image;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.render.TextureBuffer;
import org.fogofwarlabs.sc4j.engine.resource.texel.TexelFormat;
import org.jetbrains.annotations.NotNull;

import java.nio.ByteBuffer;

/**
 * Holds the texel count of a {@link TextureBuffer} of an {@link ImageGraphicsDevice}; its texels are not kept.
 */
final class ImageTextureBuffer implements TextureBuffer {
    private final @NotNull ImageGraphicsDevice device;
    private final @NotNull TexelFormat format;

    private int texelCount;

    /**
     * Creates an empty {@link ImageTextureBuffer} instance.
     *
     * @param device the device that created it
     * @param format the uncompressed texel format
     */
    ImageTextureBuffer(@NotNull ImageGraphicsDevice device, @NotNull TexelFormat format) {
        this.device = device;
        this.format = format;

        this.texelCount = 0;
    }

    /**
     * @return the format of the texels
     */
    @Override
    public @NotNull TexelFormat getFormat() {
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

        int texelCount = texels.remaining() / this.format.getUnitBytes();

        this.device.resizeBuffer((long) this.texelCount * this.format.getUnitBytes(), (long) texelCount * this.format.getUnitBytes());
        this.texelCount = texelCount;
    }


    /**
     * Disposes resources: stops counting the texels in the device's memory; a software buffer holds no texels. Closing again does nothing.
     */
    @Override
    public void close() {
        this.device.resizeBuffer((long) this.texelCount * this.format.getUnitBytes(), 0);
        this.texelCount = 0;
    }
}
