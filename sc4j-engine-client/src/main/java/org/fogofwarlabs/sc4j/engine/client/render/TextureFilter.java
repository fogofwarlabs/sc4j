package org.fogofwarlabs.sc4j.engine.client.render;

/**
 * Names how a texture is sampled between texels.
 */
public enum TextureFilter {
    /**
     * The nearest texel.
     */
    NEAREST,
    /**
     * The linear blend of the four nearest texels.
     */
    LINEAR
}
