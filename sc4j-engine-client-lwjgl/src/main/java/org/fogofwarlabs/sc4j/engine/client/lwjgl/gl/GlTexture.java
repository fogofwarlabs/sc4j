package org.fogofwarlabs.sc4j.engine.client.lwjgl.gl;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.render.Texture;
import org.fogofwarlabs.sc4j.engine.client.render.TextureFormat;
import org.fogofwarlabs.sc4j.engine.client.render.TextureSampling;
import org.jetbrains.annotations.NotNull;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;

import static org.lwjgl.opengl.GL33C.*;

/**
 * Holds an OpenGL two-dimensional texture of a {@link GlGraphicsDevice}: the {@link Texture} of the OpenGL device. Writes and sampling
 * changes bind it on texture unit {@code 0}; a pass binds its textures again at each draw.
 */
final class GlTexture implements Texture {
    private final @NotNull GlGraphicsDevice device;

    private final int name;

    private final int width;
    private final int height;
    private final @NotNull TextureFormat format;

    private @NotNull TextureSampling sampling;

    private boolean closed;

    /**
     * Creates a {@link GlTexture} instance: allocates the texture with undefined texels.
     *
     * @param device   the device that creates it
     * @param width    the width in texels
     * @param height   the height in texels
     * @param format   the texel format
     * @param sampling the sampling
     */
    GlTexture(@NotNull GlGraphicsDevice device, int width, int height, @NotNull TextureFormat format, @NotNull TextureSampling sampling) {
        this.device = device;

        this.name = glGenTextures();

        this.width  = width;
        this.height = height;
        this.format = format;

        this.sampling = sampling;

        this.closed = false;

        device.flushCanvas();
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, this.name);
        GlFormatUtils.applySampling(GL_TEXTURE_2D, sampling);

        if (format.isCompressed()) {
            glCompressedTexImage2D(GL_TEXTURE_2D, 0, GlFormatUtils.toInternalFormat(format), width, height, 0, format.getDataSize(width, height), 0L);
        } else {
            glTexImage2D(GL_TEXTURE_2D, 0, GlFormatUtils.toInternalFormat(format), width, height, 0,
                         GlFormatUtils.toPixelFormat(format), GlFormatUtils.toPixelType(format), (ByteBuffer) null);
        }
    }

    /**
     * @return the OpenGL texture name
     */
    int getName() {
        return this.name;
    }

    /**
     * @return the texel layout
     */
    @Override
    public @NotNull TextureFormat getFormat() {
        return this.format;
    }

    /**
     * @return the width in texels
     */
    @Override
    public int getWidth() {
        return this.width;
    }

    /**
     * @return the height in texels
     */
    @Override
    public int getHeight() {
        return this.height;
    }

    /**
     * @return the sampling of the texture
     */
    @Override
    public @NotNull TextureSampling getSampling() {
        return this.sampling;
    }

    /**
     * Sets how the texture is sampled from now on, for example a target that is drawn scaled in one frame and pixel-exact in the next.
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
    @Override
    public void write(int x, int y, int width, int height, @NotNull ByteBuffer texels) {
        if (x < 0 || y < 0 || width < 0 || height < 0 || x + width > this.width || y + height > this.height) {
            throw Exceptions.newIndexOutOfBoundsException("The rectangle {0}, {1}, {2} by {3} is outside the texture.", x, y, width, height);
        }

        int size = this.format.getDataSize(width, height);

        if (texels.remaining() < size) {
            throw Exceptions.newIllegalArgumentException("{0} texels of {1} by {2} need {3} bytes, not {4}.", this.format, width, height,
                                                         size, texels.remaining());
        }

        ByteBuffer data = this.device.stageBytes(texels, size);

        this.bind();
        glPixelStorei(GL_UNPACK_ALIGNMENT, 1);

        if (this.format.isCompressed()) {
            glCompressedTexSubImage2D(GL_TEXTURE_2D, 0, x, y, width, height, GlFormatUtils.toInternalFormat(this.format), data);
        } else {
            glTexSubImage2D(GL_TEXTURE_2D, 0, x, y, width, height,
                            GlFormatUtils.toPixelFormat(this.format), GlFormatUtils.toPixelType(this.format), data);
        }
    }

    /**
     * Replaces rows of an {@link TextureFormat#RGBA8} texture from packed {@code 0xRRGGBBAA} ints of the whole texture, for an image of which
     * only some rows changed. The rows upload as {@code GL_UNSIGNED_INT_8_8_8_8} without a byte conversion.
     *
     * @param top    the first row to replace
     * @param bottom the last row to replace; nothing is replaced when it is above the first
     * @param pixels the whole texture's row-major texels, top row first
     * @throws IllegalArgumentException if the texture is not {@link TextureFormat#RGBA8} or the pixels do not cover the rows
     * @throws IllegalStateException    if the texture is closed
     */
    @Override
    public void writeRows(int top, int bottom, int @NotNull [] pixels) {
        int rows = bottom - top + 1;

        if (this.format != TextureFormat.RGBA8) {
            throw Exceptions.newIllegalArgumentException("Packed pixels fill RGBA8 textures, not {0}.", this.format);
        }

        if (rows <= 0) {
            return;
        }

        if (top < 0 || bottom >= this.height || pixels.length < (bottom + 1) * this.width) {
            throw Exceptions.newIllegalArgumentException("The texels do not cover rows {0} to {1}.", top, bottom);
        }

        IntBuffer buffer = this.device.getStagingPixels(this.width * rows);

        buffer.put(0, pixels, top * this.width, this.width * rows);

        this.bind();
        glPixelStorei(GL_UNPACK_ALIGNMENT, Integer.BYTES);
        glTexSubImage2D(GL_TEXTURE_2D, 0, 0, top, this.width, rows, GL_RGBA, GL_UNSIGNED_INT_8_8_8_8, buffer.slice(0, this.width * rows));
    }

    /**
     * Uploads RGBA bytes over the whole texture.
     *
     * @param rgbaPixels the row-major RGBA bytes, top row first
     */
    void writeRgba(byte @NotNull [] rgbaPixels) {
        this.write(0, 0, this.width, this.height, ByteBuffer.wrap(rgbaPixels));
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
     * Disposes resources: deletes the texture. Closing again does nothing.
     */
    @Override
    public void close() {
        if (this.closed) {
            return;
        }

        this.closed = true;

        this.device.flushCanvas();
        glDeleteTextures(this.name);
    }
}
