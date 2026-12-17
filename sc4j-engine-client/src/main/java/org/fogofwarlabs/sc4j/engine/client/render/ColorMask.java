package org.fogofwarlabs.sc4j.engine.client.render;

/**
 * Holds the channel bits of a colour target's write mask ({@link RenderPass#setColorMask}): a combination of {@link #RED}, {@link #GREEN},
 * {@link #BLUE} and {@link #ALPHA}, {@link #ALL} or {@link #NONE}.
 */
public final class ColorMask {
    /**
     * No channel is written.
     */
    public static final int NONE = 0;
    /**
     * The red channel is written.
     */
    public static final int RED = 1;
    /**
     * The green channel is written.
     */
    public static final int GREEN = 1 << 1;
    /**
     * The blue channel is written.
     */
    public static final int BLUE = 1 << 2;
    /**
     * The alpha channel is written.
     */
    public static final int ALPHA = 1 << 3;
    /**
     * Every channel is written.
     */
    public static final int ALL = RED | GREEN | BLUE | ALPHA;

    private ColorMask() {
    }
}
