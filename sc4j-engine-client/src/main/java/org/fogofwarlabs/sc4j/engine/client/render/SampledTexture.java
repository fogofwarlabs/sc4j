package org.fogofwarlabs.sc4j.engine.client.render;

import org.jetbrains.annotations.NotNull;

/**
 * Holds GPU data that a shader samples: a {@link Texture}, a {@link TextureArray} or a {@link TextureBuffer}, bound to a texture unit of a
 * {@link RenderPass} ({@link RenderPass#setTexture}). It belongs to the {@link GraphicsDevice} that created it.
 */
public interface SampledTexture extends AutoCloseable {
    /**
     * @return the texel layout
     */
    @NotNull TextureFormat getFormat();


    /**
     * Disposes resources: releases the GPU data. Closing again does nothing.
     */
    @Override
    void close();
}
