package org.fogofwarlabs.sc4j.engine.client.lwjgl.gl;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.render.Texture;
import org.fogofwarlabs.sc4j.engine.client.render.TextureLayout;
import org.fogofwarlabs.sc4j.engine.client.render.TextureSampling;
import org.fogofwarlabs.sc4j.engine.resource.texel.TexelFormat;
import org.jetbrains.annotations.NotNull;

import java.lang.foreign.MemorySegment;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;

import static org.lwjgl.opengl.GL33C.*;

/**
 * Holds an OpenGL two-dimensional texture of a {@link GlGraphicsDevice}: the {@link Texture} of the OpenGL device, with the levels and
 * swizzle of its layout. Writes and sampling changes bind it on texture unit {@code 0}; a pass binds its textures again at each draw.
 */
final class GlTexture implements Texture {
    private final @NotNull GlGraphicsDevice device;

    private final int name;

    private final @NotNull TextureLayout layout;

    private @NotNull TextureSampling sampling;

    private boolean closed;

    /**
     * Creates a {@link GlTexture} instance: allocates the levels of the layout with undefined texels.
     *
     * @param device   the device that creates it
     * @param layout   the layout, of one layer and a stored format the device takes natively
     * @param sampling the sampling
     */
    GlTexture(@NotNull GlGraphicsDevice device, @NotNull TextureLayout layout, @NotNull TextureSampling sampling) {
        this.device = device;

        this.name = glGenTextures();

        this.layout = layout;

        this.sampling = sampling;

        this.closed = false;

        device.flushCanvas();
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, this.name);
        GlFormatUtils.applySampling(GL_TEXTURE_2D, sampling);
        GlFormatUtils.allocateLevels(GL_TEXTURE_2D, layout);
    }

    /**
     * @return the OpenGL texture name
     */
    int getName() {
        return this.name;
    }

    /**
     * @return the format the texel data comes in; a texture or texture array may store it converted ({@link TextureLayout#getStoredFormat})
     */
    @Override
    public @NotNull TexelFormat getFormat() {
        return this.layout.getRequestedFormat();
    }

    /**
     * @return the width of level {@code 0} in texels
     */
    @Override
    public int getWidth() {
        return this.layout.getSpec().getWidth();
    }

    /**
     * @return the height of level {@code 0} in texels
     */
    @Override
    public int getHeight() {
        return this.layout.getSpec().getHeight();
    }

    /**
     * @return how the device stores the texels
     */
    @Override
    public @NotNull TextureLayout getLayout() {
        return this.layout;
    }

    /**
     * @return the sampling of the texture
     */
    @Override
    public @NotNull TextureSampling getSampling() {
        return this.sampling;
    }

    /**
     * Sets how the texture is sampled.
     *
     * @param sampling the sampling
     * @throws IllegalStateException if the texture is closed
     */
    @Override
    public void setSampling(@NotNull TextureSampling sampling) {
        this.bind();

        this.sampling = sampling;
        GlFormatUtils.applySampling(GL_TEXTURE_2D, sampling);
    }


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
    @Override
    public void writeLevel(int level, int x, int y, int width, int height, @NotNull MemorySegment texels) {
        if (this.closed) {
            throw Exceptions.newIllegalStateException("The texture is closed.");
        }

        int size = GlFormatUtils.checkWrite(this.layout, level, x, y, width, height, texels.byteSize());
        TexelFormat format = this.layout.getStoredFormat();
        ByteBuffer data = this.device.stageSegment(texels, size);

        this.bind();
        glPixelStorei(GL_UNPACK_ALIGNMENT, 1);

        if (format.isCompressed()) {
            glCompressedTexSubImage2D(GL_TEXTURE_2D, level, x, y, width, height, GlFormatUtils.toInternalFormat(format), data);
        } else {
            glTexSubImage2D(GL_TEXTURE_2D, level, x, y, width, height, GlFormatUtils.toPixelFormat(format), GlFormatUtils.toPixelType(format), data);
        }
    }

    /**
     * Replaces rows of level {@code 0} of an {@link TexelFormat#RGBA8} texture from packed {@code 0xAARRGGBB} pixels of the whole level with
     * straight alpha.
     * <p>
     * The rows upload as {@code GL_BGRA} with {@code GL_UNSIGNED_INT_8_8_8_8_REV} without a byte conversion.
     *
     * @param top    the first row to replace
     * @param bottom the last row to replace; nothing is replaced when it is above the first
     * @param argb   the whole level's row-major pixels, top row first
     * @throws IllegalArgumentException if the texture is not {@link TexelFormat#RGBA8} or the pixels do not cover the rows
     * @throws IllegalStateException    if the texture is closed
     */
    @Override
    public void writeArgbRows(int top, int bottom, int @NotNull [] argb) {
        int width = this.getWidth();
        int rows = bottom - top + 1;

        if (this.getFormat() != TexelFormat.RGBA8) {
            throw Exceptions.newIllegalArgumentException("Packed pixels fill RGBA8 textures, not {0}.", this.getFormat());
        }

        if (rows <= 0) {
            return;
        }

        if (top < 0 || bottom >= this.getHeight() || argb.length < (bottom + 1) * width) {
            throw Exceptions.newIllegalArgumentException("The pixels do not cover rows {0} to {1}.", top, bottom);
        }

        IntBuffer buffer = this.device.getStagingPixels(width * rows);

        buffer.put(0, argb, top * width, width * rows);

        this.bind();
        glPixelStorei(GL_UNPACK_ALIGNMENT, Integer.BYTES);
        glTexSubImage2D(GL_TEXTURE_2D, 0, 0, top, width, rows, GL_BGRA, GL_UNSIGNED_INT_8_8_8_8_REV, buffer.slice(0, width * rows));
    }

    /**
     * Uploads RGBA bytes over level {@code 0} of an {@link TexelFormat#RGBA8} texture.
     *
     * @param rgbaPixels the row-major RGBA bytes, top row first
     */
    void writeRgba(byte @NotNull [] rgbaPixels) {
        this.writeLevel(0, 0, 0, this.getWidth(), this.getHeight(), MemorySegment.ofArray(rgbaPixels));
    }

    private void bind() {
        if (this.closed) {
            throw Exceptions.newIllegalStateException("The texture is closed.");
        }

        this.device.flushCanvas();
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, this.name);
    }


    /**
     * Disposes resources: deletes the texture and stops counting it in the device's memory. Closing again does nothing.
     */
    @Override
    public void close() {
        if (this.closed) {
            return;
        }

        this.closed = true;

        this.device.flushCanvas();
        glDeleteTextures(this.name);
        this.device.releaseTexture(this.layout);
    }
}
