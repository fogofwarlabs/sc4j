package org.fogofwarlabs.sc4j.engine.client.render;

import org.jetbrains.annotations.NotNull;

import java.nio.ByteBuffer;

/**
 * Holds layers of two-dimensional images of one size and format that a shader samples by layer index, for example the tiles of a tile set or
 * the frames of an animated mask ({@link GraphicsDevice#createTextureArray}).
 */
public interface TextureArray extends SampledTexture {
    /**
     * @return the width of a layer in texels
     */
    int getWidth();

    /**
     * @return the height of a layer in texels
     */
    int getHeight();

    /**
     * @return the number of layers
     */
    int getLayerCount();

    /**
     * @return the sampling of the layers
     */
    @NotNull TextureSampling getSampling();

    /**
     * Sets how the layers are sampled from now on.
     *
     * @param sampling the sampling
     * @throws IllegalStateException if the array is closed
     */
    void setSampling(@NotNull TextureSampling sampling);


    /**
     * Replaces the texels of one layer.
     *
     * @param layer  the layer, from {@code 0} below {@link #getLayerCount()}
     * @param texels the layer's texels in the array's format ({@link TextureFormat#getDataSize}), from the buffer's position
     * @throws IllegalArgumentException  if the buffer holds fewer bytes than a layer needs
     * @throws IndexOutOfBoundsException if the layer is outside the array
     * @throws IllegalStateException     if the array is closed
     */
    void writeLayer(int layer, @NotNull ByteBuffer texels);


    /**
     * Disposes resources: releases the layers. Closing again does nothing.
     */
    @Override
    void close();
}
