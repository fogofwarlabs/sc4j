package org.fogofwarlabs.sc4j.engine.client.render;

import org.jetbrains.annotations.NotNull;

import java.nio.ByteBuffer;

/**
 * Holds a two-dimensional image of a {@link GraphicsDevice} ({@link GraphicsDevice#createTexture}, {@link Canvas#uploadTexture}) that canvases
 * draw, passes sample and a {@link RenderTarget} draws into as a colour target.
 * <p>
 * Texel rows count from the top of the image as it was written. A texture drawn into as a colour target holds the rows in the target's order;
 * it shows upright when sampled with the top and bottom texture coordinates swapped.
 */
public interface Texture extends SampledTexture {
    /**
     * @return the width in texels
     */
    int getWidth();

    /**
     * @return the height in texels
     */
    int getHeight();

    /**
     * @return the sampling of the texture
     */
    @NotNull TextureSampling getSampling();

    /**
     * Sets how the texture is sampled.
     *
     * @param sampling the sampling
     * @throws IllegalStateException if the texture is closed
     */
    void setSampling(@NotNull TextureSampling sampling);


    /**
     * Replaces a rectangle of texels. A compressed format takes whole blocks: the rectangle starts on a block boundary.
     *
     * @param x      the left texel
     * @param y      the top texel
     * @param width  the width in texels
     * @param height the height in texels
     * @param texels the texels in the texture's format ({@link TextureFormat#getDataSize}), from the buffer's position
     * @throws IllegalArgumentException  if the buffer holds fewer bytes than the rectangle needs
     * @throws IndexOutOfBoundsException if the rectangle is not inside the texture
     * @throws IllegalStateException     if the texture is closed
     */
    void write(int x, int y, int width, int height, @NotNull ByteBuffer texels);

    /**
     * Replaces every texel of an {@link TextureFormat#RGBA8} texture from packed {@code 0xRRGGBBAA} ints.
     *
     * @param pixels the row-major texels, top row first, {@code width * height} of them
     * @throws IllegalArgumentException if the texture is not {@link TextureFormat#RGBA8} or the pixels do not cover it
     * @throws IllegalStateException    if the texture is closed
     */
    default void writePixels(int @NotNull [] pixels) {
        this.writeRows(0, this.getHeight() - 1, pixels);
    }

    /**
     * Replaces rows of an {@link TextureFormat#RGBA8} texture from packed {@code 0xRRGGBBAA} ints of the whole texture.
     *
     * @param top    the first row to replace
     * @param bottom the last row to replace; nothing is replaced when it is above the first
     * @param pixels the whole texture's row-major texels, top row first
     * @throws IllegalArgumentException if the texture is not {@link TextureFormat#RGBA8} or the pixels do not cover the rows
     * @throws IllegalStateException    if the texture is closed
     */
    void writeRows(int top, int bottom, int @NotNull [] pixels);


    /**
     * Disposes resources: releases the texels. Closing again does nothing.
     */
    @Override
    void close();
}
