package org.fogofwarlabs.sc4j.engine.client.render;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.resource.texel.TexelFormat;
import org.jetbrains.annotations.NotNull;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.nio.ByteBuffer;

/**
 * Holds a two-dimensional image of a {@link GraphicsDevice} ({@link GraphicsDevice#createTexture}, {@link Canvas#uploadTexture}) that canvases
 * draw, passes sample and a {@link RenderTarget} draws into as a colour target. It has the levels and swizzle of its spec and stores its texels
 * as its layout says ({@link #getLayout()}).
 * <p>
 * Texel rows count from the top of the image as it was written. A texture drawn into as a colour target holds the rows in the target's order;
 * it shows upright when sampled with the top and bottom texture coordinates swapped.
 */
public interface Texture extends SampledTexture {
    /**
     * @return the width of level {@code 0} in texels
     */
    int getWidth();

    /**
     * @return the height of level {@code 0} in texels
     */
    int getHeight();

    /**
     * @return how the device stores the texels
     */
    @NotNull TextureLayout getLayout();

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
     * Replaces a rectangle of texels of one level with texels in the stored format ({@link TextureLayout#getStoredFormat}). A compressed format
     * takes whole blocks: the rectangle starts on a block boundary and ends on one or at the level's edge.
     *
     * @param level  the level, from {@code 0} below the spec's level count
     * @param x      the left texel
     * @param y      the top texel
     * @param width  the width in texels
     * @param height the height in texels
     * @param texels the texels in the stored format ({@link TexelFormat#getDataSize}), from the segment's start
     * @throws IllegalArgumentException  if the segment holds fewer bytes than the rectangle needs or a block rectangle is off the block grid
     * @throws IndexOutOfBoundsException if the level is outside the levels or the rectangle is not inside the level
     * @throws IllegalStateException     if the texture is closed
     */
    void writeLevel(int level, int x, int y, int width, int height, @NotNull MemorySegment texels);

    /**
     * Replaces a rectangle of texels of level {@code 0} with texels in the requested format ({@link #getFormat()}). A compressed format takes
     * whole blocks: the rectangle starts on a block boundary and ends on one or at the texture's edge.
     * <p>
     * A converted texture converts the texels on the calling thread before it writes them, which is correct but slow; data prepared for it is
     * converted ahead ({@link TextureLayout#convert}) and written with {@link #writeLevel}.
     *
     * @param x      the left texel
     * @param y      the top texel
     * @param width  the width in texels
     * @param height the height in texels
     * @param texels the texels in the requested format ({@link TexelFormat#getDataSize}), from the buffer's position
     * @throws IllegalArgumentException  if the buffer holds fewer bytes than the rectangle needs or a compressed rectangle is not on block boundaries
     * @throws IndexOutOfBoundsException if the rectangle is not inside the texture
     * @throws IllegalStateException     if the texture is closed
     * @implSpec Checks the rectangle against the texture, the requested format's blocks ({@link TexelFormat#isBlockAligned}) and the bytes,
     *         converts the texels with the layout ({@link TextureLayout#convertRectangle}) and writes them to level {@code 0} ({@link #writeLevel}).
     */
    default void write(int x, int y, int width, int height, @NotNull ByteBuffer texels) {
        if (x < 0 || y < 0 || width < 0 || height < 0 || x + width > this.getWidth() || y + height > this.getHeight()) {
            throw Exceptions.newIndexOutOfBoundsException("The rectangle {0}, {1}, {2} by {3} is outside the texture.", x, y, width, height);
        }

        TextureLayout layout = this.getLayout();
        TexelFormat format = layout.getRequestedFormat();

        if (!format.isBlockAligned(x, y, width, height, this.getWidth(), this.getHeight())) {
            throw Exceptions.newIllegalArgumentException("The rectangle {0}, {1}, {2} by {3} is not on {4} block boundaries.", x, y, width, height,
                                                         format);
        }

        long size = format.getDataSize(width, height);

        if (texels.remaining() < size) {
            throw Exceptions.newIllegalArgumentException("{0} texels of {1} by {2} need {3} bytes, not {4}.", format, width, height, size,
                                                         texels.remaining());
        }

        MemorySegment requested = MemorySegment.ofBuffer(texels).asSlice(0, size);

        if (!layout.isConverted()) {
            this.writeLevel(0, x, y, width, height, requested);

            return;
        }

        try (Arena arena = Arena.ofConfined()) {
            this.writeLevel(0, x, y, width, height, layout.convertRectangle(width, height, requested, arena));
        }
    }

    /**
     * Replaces every texel of an {@link TexelFormat#RGBA8} texture from packed {@code 0xAARRGGBB} pixels with straight alpha.
     *
     * @param argb the row-major pixels, top row first, {@code width * height} of them
     * @throws IllegalArgumentException if the texture is not {@link TexelFormat#RGBA8} or the pixels do not cover it
     * @throws IllegalStateException    if the texture is closed
     */
    default void writeArgb(int @NotNull [] argb) {
        this.writeArgbRows(0, this.getHeight() - 1, argb);
    }

    /**
     * Replaces rows of level {@code 0} of an {@link TexelFormat#RGBA8} texture from packed {@code 0xAARRGGBB} pixels of the whole level with
     * straight alpha.
     *
     * @param top    the first row to replace
     * @param bottom the last row to replace; nothing is replaced when it is above the first
     * @param argb   the whole level's row-major pixels, top row first
     * @throws IllegalArgumentException if the texture is not {@link TexelFormat#RGBA8} or the pixels do not cover the rows
     * @throws IllegalStateException    if the texture is closed
     */
    void writeArgbRows(int top, int bottom, int @NotNull [] argb);


    /**
     * Disposes resources: releases the texels. Closing again does nothing.
     */
    @Override
    void close();
}
