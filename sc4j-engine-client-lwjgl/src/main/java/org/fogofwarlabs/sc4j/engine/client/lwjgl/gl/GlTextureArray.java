package org.fogofwarlabs.sc4j.engine.client.lwjgl.gl;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.render.TextureArray;
import org.fogofwarlabs.sc4j.engine.client.render.TextureLayout;
import org.fogofwarlabs.sc4j.engine.client.render.TextureSampling;
import org.fogofwarlabs.sc4j.engine.client.render.TextureSpec;
import org.fogofwarlabs.sc4j.engine.resource.texel.TexelFormat;
import org.jetbrains.annotations.NotNull;

import java.lang.foreign.MemorySegment;
import java.nio.ByteBuffer;

import static org.lwjgl.opengl.GL33C.*;

/**
 * Holds an OpenGL two-dimensional array texture of a {@link GlGraphicsDevice}: the {@link TextureArray} of the OpenGL device, with the levels
 * and swizzle of its layout.
 */
final class GlTextureArray implements TextureArray {
    private final @NotNull GlGraphicsDevice device;

    private final int name;

    private final @NotNull TextureLayout layout;

    private @NotNull TextureSampling sampling;

    private boolean closed;

    /**
     * Creates a {@link GlTextureArray} instance: allocates the levels of the layout with undefined texels.
     *
     * @param device   the device that creates it
     * @param layout   the layout, of a stored format the device takes natively
     * @param sampling the sampling
     */
    GlTextureArray(@NotNull GlGraphicsDevice device, @NotNull TextureLayout layout, @NotNull TextureSampling sampling) {
        this.device = device;

        this.name = glGenTextures();

        this.layout = layout;

        this.sampling = sampling;

        this.closed = false;

        device.flushCanvas();
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D_ARRAY, this.name);
        GlFormatUtils.applySampling(GL_TEXTURE_2D_ARRAY, sampling);
        GlFormatUtils.allocateLevels(GL_TEXTURE_2D_ARRAY, layout);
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
        this.bind();

        this.sampling = sampling;
        GlFormatUtils.applySampling(GL_TEXTURE_2D_ARRAY, sampling);
    }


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
    @Override
    public void writeLayerLevel(int layer, int level, @NotNull MemorySegment texels) {
        if (this.closed) {
            throw Exceptions.newIllegalStateException("The texture array is closed.");
        }

        if (layer < 0 || layer >= this.getLayerCount()) {
            throw Exceptions.newIndexOutOfBoundsException("Layer {0} is outside {1} layers.", layer, this.getLayerCount());
        }

        TextureSpec spec = this.layout.getSpec();
        int width = spec.getLevelWidth(level);
        int height = spec.getLevelHeight(level);
        int size = GlFormatUtils.checkWrite(this.layout, level, 0, 0, width, height, texels.byteSize());
        TexelFormat format = this.layout.getStoredFormat();
        ByteBuffer data = this.device.stageSegment(texels, size);

        this.bind();
        glPixelStorei(GL_UNPACK_ALIGNMENT, 1);

        if (format.isCompressed()) {
            glCompressedTexSubImage3D(GL_TEXTURE_2D_ARRAY, level, 0, 0, layer, width, height, 1, GlFormatUtils.toInternalFormat(format), data);
        } else {
            glTexSubImage3D(GL_TEXTURE_2D_ARRAY, level, 0, 0, layer, width, height, 1,
                            GlFormatUtils.toPixelFormat(format), GlFormatUtils.toPixelType(format), data);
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
     * Disposes resources: deletes the texture and stops counting it in the device's memory. Closing again does nothing.
     */
    @Override
    public void close() {
        if (this.closed) {
            return;
        }

        this.closed = true;

        glDeleteTextures(this.name);
        this.device.releaseTextureArray(this.layout);
    }
}
