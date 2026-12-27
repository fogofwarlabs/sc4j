package org.fogofwarlabs.sc4j.engine.client.render;

/**
 * Names how a texture with more than one level is sampled between its levels when it is drawn smaller than its texels.
 */
public enum MipFilter {
    /**
     * Level {@code 0} only.
     */
    NONE,
    /**
     * The nearest level.
     */
    NEAREST,
    /**
     * The linear blend of the two nearest levels.
     */
    LINEAR
}
