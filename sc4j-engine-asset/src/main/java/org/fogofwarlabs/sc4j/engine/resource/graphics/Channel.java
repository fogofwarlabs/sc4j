package org.fogofwarlabs.sc4j.engine.resource.graphics;

/**
 * Names a channel of a texel, or a constant, that a {@link Swizzle} reads a channel from.
 */
public enum Channel {
    /**
     * The red channel.
     */
    RED,
    /**
     * The green channel.
     */
    GREEN,
    /**
     * The blue channel.
     */
    BLUE,
    /**
     * The alpha channel.
     */
    ALPHA,
    /**
     * The constant {@code 0}.
     */
    ZERO,
    /**
     * The constant {@code 1}, the full value of a channel.
     */
    ONE
}
