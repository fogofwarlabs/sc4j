package org.fogofwarlabs.sc4j.engine.client.render;

/**
 * Names how a texture is sampled outside its {@code 0} to {@code 1} coordinates.
 */
public enum TextureWrap {
    /**
     * The edge texels repeat outward.
     */
    CLAMP,
    /**
     * The texture tiles.
     */
    REPEAT
}
