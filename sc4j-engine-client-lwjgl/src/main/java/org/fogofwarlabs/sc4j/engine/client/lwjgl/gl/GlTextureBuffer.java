package org.fogofwarlabs.sc4j.engine.client.lwjgl.gl;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.render.TextureBuffer;
import org.fogofwarlabs.sc4j.engine.resource.texel.TexelFormat;
import org.jetbrains.annotations.NotNull;

import java.nio.ByteBuffer;

import static org.lwjgl.opengl.GL33C.*;

/**
 * Holds an OpenGL buffer texture of a {@link GlGraphicsDevice}: the {@link TextureBuffer} of the OpenGL device, whose buffer is replaced as a
 * whole on each write.
 */
final class GlTextureBuffer implements TextureBuffer {
    private final @NotNull GlGraphicsDevice device;

    private final @NotNull TexelFormat format;

    private final int buffer;
    private final int texture;

    private int texelCount;

    private boolean closed;

    /**
     * Creates a {@link GlTextureBuffer} instance with an empty buffer.
     *
     * @param device the device that creates it, whose staging memory its writes use
     * @param format the uncompressed texel format
     */
    GlTextureBuffer(@NotNull GlGraphicsDevice device, @NotNull TexelFormat format) {
        this.device = device;

        this.format = format;

        this.buffer  = glGenBuffers();
        this.texture = glGenTextures();

        this.texelCount = 0;

        this.closed = false;

        glBindBuffer(GL_TEXTURE_BUFFER, this.buffer);
        glBufferData(GL_TEXTURE_BUFFER, 0L, GL_STREAM_DRAW);
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_BUFFER, this.texture);
        glTexBuffer(GL_TEXTURE_BUFFER, GlFormatUtils.toInternalFormat(format), this.buffer);
        glBindBuffer(GL_TEXTURE_BUFFER, 0);
    }

    /**
     * @return the OpenGL texture name
     */
    int getName() {
        return this.texture;
    }

    /**
     * @return the format of the texels
     */
    @Override
    public @NotNull TexelFormat getFormat() {
        return this.format;
    }

    /**
     * @return the number of texels written last, {@code 0} before the first write
     */
    @Override
    public int getTexelCount() {
        return this.texelCount;
    }


    /**
     * Replaces the contents.
     *
     * @param texels whole texels in the buffer's format, from the buffer's position to its limit
     * @throws IllegalArgumentException if the bytes are not whole texels
     * @throws IllegalStateException    if the buffer is closed
     */
    @Override
    public void write(@NotNull ByteBuffer texels) {
        if (this.closed) {
            throw Exceptions.newIllegalStateException("The texture buffer is closed.");
        }

        int length = texels.remaining();

        if (length % this.format.getUnitBytes() != 0) {
            throw Exceptions.newIllegalArgumentException("{0} bytes are not whole {1} texels.", length, this.format);
        }

        glBindBuffer(GL_TEXTURE_BUFFER, this.buffer);
        glBufferData(GL_TEXTURE_BUFFER, this.device.stageBytes(texels, length), GL_STREAM_DRAW);
        glBindBuffer(GL_TEXTURE_BUFFER, 0);

        this.device.resizeBuffer((long) this.texelCount * this.format.getUnitBytes(), length);
        this.texelCount = length / this.format.getUnitBytes();
    }


    /**
     * Disposes resources: deletes the texture and its buffer and stops counting the texels in the device's memory. Closing again does nothing.
     */
    @Override
    public void close() {
        if (this.closed) {
            return;
        }

        this.closed = true;

        glDeleteTextures(this.texture);
        glDeleteBuffers(this.buffer);
        this.device.resizeBuffer((long) this.texelCount * this.format.getUnitBytes(), 0);
    }
}
