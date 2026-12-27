package org.fogofwarlabs.sc4j.engine.client.render.image;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.render.*;
import org.fogofwarlabs.sc4j.engine.resource.texel.TexelFormat;
import org.jetbrains.annotations.NotNull;

import java.lang.foreign.MemorySegment;

/**
 * Holds a {@link TextureArray} of an {@link ImageGraphicsDevice}: each layer is a Java2D picture of level {@code 0}, kept as an
 * {@link ImageTexture} keeps its texels; writes of other levels are checked and not kept.
 */
final class ImageTextureArray implements TextureArray {
    private final @NotNull ImageGraphicsDevice device;
    private final @NotNull TextureLayout layout;
    private final @NotNull ImageTexture @NotNull [] layers;

    private @NotNull TextureSampling sampling;

    private boolean closed;

    /**
     * Creates an {@link ImageTextureArray} instance.
     *
     * @param device   the device that created it
     * @param layout   the layout, of a stored format the device takes natively
     * @param sampling the sampling
     */
    ImageTextureArray(@NotNull ImageGraphicsDevice device, @NotNull TextureLayout layout, @NotNull TextureSampling sampling) {
        TextureSpec spec = layout.getSpec();
        TextureLayout layerLayout = new StandardTextureLayout(spec.withLayers(1), layout.getStoredFormat());

        this.device = device;
        this.layout = layout;
        this.layers = new ImageTexture[spec.getLayerCount()];

        for (int layer = 0; layer < this.layers.length; layer++) {
            this.layers[layer] = new ImageTexture(device, layerLayout, sampling);
        }

        this.sampling = sampling;

        this.closed = false;
    }

    /**
     * @return the device that created the array
     */
    @NotNull ImageGraphicsDevice getDevice() {
        return this.device;
    }

    /**
     * @return the format the texel data comes in; a texture or texture array may store it converted ({@link TextureLayout#getStoredFormat})
     */
    @Override
    public @NotNull TexelFormat getFormat() {
        return this.layout.getRequestedFormat();
    }

    /**
     * @return the width of level {@code 0} of a layer in texels
     */
    @Override
    public int getWidth() {
        return this.layout.getSpec().getWidth();
    }

    /**
     * @return the height of level {@code 0} of a layer in texels
     */
    @Override
    public int getHeight() {
        return this.layout.getSpec().getHeight();
    }

    /**
     * @return the number of layers
     */
    @Override
    public int getLayerCount() {
        return this.layout.getSpec().getLayerCount();
    }

    /**
     * @return how the device stores the texels
     */
    @Override
    public @NotNull TextureLayout getLayout() {
        return this.layout;
    }

    /**
     * @return the sampling of the layers
     */
    @Override
    public @NotNull TextureSampling getSampling() {
        return this.sampling;
    }

    /**
     * Sets how the layers are sampled.
     *
     * @param sampling the sampling
     * @throws IllegalStateException if the array is closed
     */
    @Override
    public void setSampling(@NotNull TextureSampling sampling) {
        this.requireOpen();

        this.sampling = sampling;

        for (ImageTexture texture : this.layers) {
            texture.setSampling(sampling);
        }
    }


    /**
     * Replaces the texels of one level of one layer with texels in the stored format ({@link TextureLayout#getStoredFormat}); the texels of
     * level {@code 0} are kept, those of other levels are checked.
     *
     * @param layer  the layer, from {@code 0} below {@link #getLayerCount()}
     * @param level  the level, from {@code 0} below the spec's level count
     * @param texels the level's texels in the stored format ({@link TextureLayout#getStoredSize}), from the segment's start
     * @throws IllegalArgumentException  if the segment holds fewer bytes than the level needs
     * @throws IndexOutOfBoundsException if the layer or the level is outside the array
     * @throws IllegalStateException     if the array is closed
     */
    @Override
    public void writeLayerLevel(int layer, int level, @NotNull MemorySegment texels) {
        TextureSpec spec = this.layout.getSpec();

        this.getLayerTexture(layer).writeLevel(level, 0, 0, spec.getLevelWidth(level), spec.getLevelHeight(level), texels);
    }

    /**
     * Returns the picture of a layer, drawn as a texture ({@link ImageCanvas#drawTextureLayer}).
     *
     * @param layer the layer, from {@code 0} below {@link #getLayerCount()}
     * @return the layer's texture
     * @throws IndexOutOfBoundsException if the layer is outside the array
     * @throws IllegalStateException     if the array is closed
     */
    @NotNull ImageTexture getLayerTexture(int layer) {
        this.requireOpen();

        if (layer < 0 || layer >= this.layers.length) {
            throw Exceptions.newIndexOutOfBoundsException("Layer {0} is outside {1} layers.", layer, this.layers.length);
        }

        return this.layers[layer];
    }

    private void requireOpen() {
        if (this.closed) {
            throw Exceptions.newIllegalStateException("The texture array is closed.");
        }
    }


    /**
     * Disposes resources: drops the layers' tinted and swizzled copies and stops counting the layers in the device's memory; a Java2D picture
     * needs no release. Closing again does nothing.
     */
    @Override
    public void close() {
        if (this.closed) {
            return;
        }

        this.closed = true;

        for (ImageTexture texture : this.layers) {
            texture.invalidate();
        }

        this.device.releaseTextureArray(this.layout);
    }
}
