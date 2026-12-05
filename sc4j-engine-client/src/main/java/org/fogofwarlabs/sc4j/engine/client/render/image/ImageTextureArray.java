package org.fogofwarlabs.sc4j.engine.client.render.image;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.render.TextureArray;
import org.fogofwarlabs.sc4j.engine.client.render.TextureFormat;
import org.fogofwarlabs.sc4j.engine.client.render.TextureSampling;
import org.jetbrains.annotations.NotNull;

import java.nio.ByteBuffer;

/**
 * Holds the layer size of a {@link TextureArray} of an {@link ImageGraphicsDevice}; its texels are not kept.
 */
final class ImageTextureArray implements TextureArray {
    private final int width;
    private final int height;
    private final int layerCount;
    private final @NotNull TextureFormat format;

    private @NotNull TextureSampling sampling;

    /**
     * Creates an {@link ImageTextureArray} instance.
     *
     * @param width      the width of a layer in texels
     * @param height     the height of a layer in texels
     * @param layerCount the number of layers
     * @param format     the texel format
     * @param sampling   the sampling
     */
    ImageTextureArray(int width, int height, int layerCount, @NotNull TextureFormat format, @NotNull TextureSampling sampling) {
        this.width      = width;
        this.height     = height;
        this.layerCount = layerCount;
        this.format     = format;

        this.sampling = sampling;
    }

    /**
     * @return the texel layout
     */
    @Override
    public @NotNull TextureFormat getFormat() {
        return this.format;
    }

    /**
     * @return the width of a layer in texels
     */
    @Override
    public int getWidth() {
        return this.width;
    }

    /**
     * @return the height of a layer in texels
     */
    @Override
    public int getHeight() {
        return this.height;
    }

    /**
     * @return the number of layers
     */
    @Override
    public int getLayerCount() {
        return this.layerCount;
    }

    /**
     * @return the sampling of the layers
     */
    @Override
    public @NotNull TextureSampling getSampling() {
        return this.sampling;
    }

    /**
     * Sets how the layers are sampled from now on.
     *
     * @param sampling the sampling
     */
    @Override
    public void setSampling(@NotNull TextureSampling sampling) {
        this.sampling = sampling;
    }


    /**
     * Replaces the texels of one layer: checks the layer and the size of the texels, which are not kept.
     *
     * @param layer  the layer, from {@code 0} below {@link #getLayerCount()}
     * @param texels the layer's texels in the array's format ({@link TextureFormat#getDataSize}), from the buffer's position
     * @throws IllegalArgumentException  if the buffer holds fewer bytes than a layer needs
     * @throws IndexOutOfBoundsException if the layer is outside the array
     */
    @Override
    public void writeLayer(int layer, @NotNull ByteBuffer texels) {
        if (layer < 0 || layer >= this.layerCount) {
            throw Exceptions.newIndexOutOfBoundsException("Layer {0} is outside {1} layers.", layer, this.layerCount);
        }

        int size = this.format.getDataSize(this.width, this.height);

        if (texels.remaining() < size) {
            throw Exceptions.newIllegalArgumentException("A layer needs {0} bytes, not {1}.", size, texels.remaining());
        }
    }


    /**
     * Disposes resources: a software array holds no layers. Closing again does nothing.
     */
    @Override
    public void close() {
    }
}
