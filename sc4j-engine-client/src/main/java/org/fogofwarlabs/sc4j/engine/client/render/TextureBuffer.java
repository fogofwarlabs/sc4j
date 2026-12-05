package org.fogofwarlabs.sc4j.engine.client.render;

import org.jetbrains.annotations.NotNull;

import java.nio.ByteBuffer;

/**
 * Holds a one-dimensional list of texels that a shader reads by index, for example the lights of a frame ({@link GraphicsDevice#createTextureBuffer}).
 * Its contents are replaced as a whole, typically once per frame.
 */
public interface TextureBuffer extends SampledTexture {
    /**
     * @return the number of texels written last, {@code 0} before the first write
     */
    int getTexelCount();


    /**
     * Replaces the contents.
     *
     * @param texels whole texels in the buffer's format, from the buffer's position to its limit
     * @throws IllegalArgumentException if the bytes are not whole texels
     * @throws IllegalStateException    if the buffer is closed
     */
    void write(@NotNull ByteBuffer texels);


    /**
     * Disposes resources: releases the texels. Closing again does nothing.
     */
    @Override
    void close();
}
