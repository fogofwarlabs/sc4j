package org.fogofwarlabs.sc4j.engine.client.lwjgl.gl;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.render.TextureArray;
import org.fogofwarlabs.sc4j.engine.client.render.TextureFormat;
import org.fogofwarlabs.sc4j.engine.client.render.TextureSampling;
import org.jetbrains.annotations.NotNull;

import java.nio.ByteBuffer;

import static org.lwjgl.opengl.GL33C.*;

/**
 * Holds an OpenGL two-dimensional array texture of a {@link GlGraphicsDevice}: the {@link TextureArray} of the OpenGL device.
 */
final class GlTextureArray implements TextureArray {
    private final @NotNull GlGraphicsDevice device;

    private final int name;

    private final int width;
    private final int height;
    private final int layerCount;
    private final @NotNull TextureFormat format;

    private @NotNull TextureSampling sampling;

    private boolean closed;

    /**
     * Creates a {@link GlTextureArray} instance: allocates the layers with undefined texels.
     *
     * @param device     the device that creates it
     * @param width      the width of a layer in texels
     * @param height     the height of a layer in texels
     * @param layerCount the number of layers
     * @param format     the texel format
     * @param sampling   the sampling
     */
    GlTextureArray(@NotNull GlGraphicsDevice device, int width, int height, int layerCount,
                   @NotNull TextureFormat format, @NotNull TextureSampling sampling) {
        this.device = device;

        this.name = glGenTextures();

        this.width      = width;
        this.height     = height;
        this.layerCount = layerCount;
        this.format     = format;

        this.sampling = sampling;

        this.closed = false;

        device.flushCanvas();
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D_ARRAY, this.name);
        GlFormatUtils.applySampling(GL_TEXTURE_2D_ARRAY, sampling);

        if (format.isCompressed()) {
            glCompressedTexImage3D(GL_TEXTURE_2D_ARRAY, 0, GlFormatUtils.toInternalFormat(format), width, height, layerCount, 0,
                                   format.getDataSize(width, height) * layerCount, 0L);
        } else {
            glTexImage3D(GL_TEXTURE_2D_ARRAY, 0, GlFormatUtils.toInternalFormat(format), width, height, layerCount, 0,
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
     * @throws IllegalStateException if the array is closed
     */
    @Override
    public void setSampling(@NotNull TextureSampling sampling) {
        this.bind();

        this.sampling = sampling;
        GlFormatUtils.applySampling(GL_TEXTURE_2D_ARRAY, sampling);
    }


    /**
     * Replaces the texels of one layer.
     *
     * @param layer  the layer, from {@code 0} below {@link #getLayerCount()}
     * @param texels the layer's texels in the array's format ({@link TextureFormat#getDataSize}), from the buffer's position
     * @throws IllegalArgumentException  if the buffer holds fewer bytes than a layer needs
     * @throws IndexOutOfBoundsException if the layer is outside the array
     * @throws IllegalStateException     if the array is closed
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

        ByteBuffer data = this.device.stageBytes(texels, size);

        this.bind();
        glPixelStorei(GL_UNPACK_ALIGNMENT, 1);

        if (this.format.isCompressed()) {
            glCompressedTexSubImage3D(GL_TEXTURE_2D_ARRAY, 0, 0, 0, layer, this.width, this.height, 1,
                                      GlFormatUtils.toInternalFormat(this.format), data);
        } else {
            glTexSubImage3D(GL_TEXTURE_2D_ARRAY, 0, 0, 0, layer, this.width, this.height, 1,
                            GlFormatUtils.toPixelFormat(this.format), GlFormatUtils.toPixelType(this.format), data);
        }
    }

    private void bind() {
        if (this.closed) {
            throw Exceptions.newIllegalStateException("The texture array is closed.");
        }

        this.device.flushCanvas();
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D_ARRAY, this.name);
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

        glDeleteTextures(this.name);
    }
}
