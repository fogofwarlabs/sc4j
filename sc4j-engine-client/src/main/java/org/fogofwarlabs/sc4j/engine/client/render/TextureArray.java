package org.fogofwarlabs.sc4j.engine.client.render;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.resource.texel.TexelFormat;
import org.jetbrains.annotations.NotNull;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.nio.ByteBuffer;

/**
 * Holds layers of two-dimensional images of one size and format that a shader samples by layer index
 * ({@link GraphicsDevice#createTextureArray}). It has the levels and swizzle of its spec and stores its texels as its layout says
 * ({@link #getLayout()}).
 */
public interface TextureArray extends SampledTexture {
    /**
     * @return the width of level {@code 0} of a layer in texels
     */
    int getWidth();

    /**
     * @return the height of level {@code 0} of a layer in texels
     */
    int getHeight();

    /**
     * @return the number of layers
     */
    int getLayerCount();

    /**
     * @return how the device stores the texels
     */
    @NotNull TextureLayout getLayout();

    /**
     * @return the sampling of the layers
     */
    @NotNull TextureSampling getSampling();

    /**
     * Sets how the layers are sampled.
     *
     * @param sampling the sampling
     * @throws IllegalStateException if the array is closed
     */
    void setSampling(@NotNull TextureSampling sampling);


    /**
     * Replaces the texels of one level of one layer with texels in the stored format ({@link TextureLayout#getStoredFormat}).
     *
     * @param layer  the layer, from {@code 0} below {@link #getLayerCount()}
     * @param level  the level, from {@code 0} below the spec's level count
     * @param texels the level's texels in the stored format ({@link TextureLayout#getStoredSize}), from the segment's start
     * @throws IllegalArgumentException  if the segment holds fewer bytes than the level needs
     * @throws IndexOutOfBoundsException if the layer or the level is outside the array
     * @throws IllegalStateException     if the array is closed
     */
    void writeLayerLevel(int layer, int level, @NotNull MemorySegment texels);

    /**
     * Replaces the texels of level {@code 0} of one layer with texels in the requested format ({@link #getFormat()}).
     * <p>
     * A converted array converts the texels on the calling thread before it writes them, which is correct but slow; data prepared for it is
     * converted ahead ({@link TextureLayout#convert}) and written with {@link #writeLayerLevel}.
     *
     * @param layer  the layer, from {@code 0} below {@link #getLayerCount()}
     * @param texels the layer's texels in the requested format ({@link TexelFormat#getDataSize}), from the buffer's position
     * @throws IllegalArgumentException  if the buffer holds fewer bytes than a layer needs
     * @throws IndexOutOfBoundsException if the layer is outside the array
     * @throws IllegalStateException     if the array is closed
     * @implSpec Converts the texels with the layout ({@link TextureLayout#convert}) and writes them to level {@code 0}
     *         ({@link #writeLayerLevel}).
     */
    default void writeLayer(int layer, @NotNull ByteBuffer texels) {
        if (layer < 0 || layer >= this.getLayerCount()) {
            throw Exceptions.newIndexOutOfBoundsException("Layer {0} is outside {1} layers.", layer, this.getLayerCount());
        }

        TextureLayout layout = this.getLayout();
        long size = layout.getRequestedFormat().getDataSize(this.getWidth(), this.getHeight());

        if (texels.remaining() < size) {
            throw Exceptions.newIllegalArgumentException("A layer needs {0} bytes, not {1}.", size, texels.remaining());
        }

        MemorySegment requested = MemorySegment.ofBuffer(texels).asSlice(0, size);

        if (!layout.isConverted()) {
            this.writeLayerLevel(layer, 0, requested);

            return;
        }

        try (Arena arena = Arena.ofConfined()) {
            this.writeLayerLevel(layer, 0, layout.convert(0, requested, arena));
        }
    }


    /**
     * Disposes resources: releases the layers. Closing again does nothing.
     */
    @Override
    void close();
}
