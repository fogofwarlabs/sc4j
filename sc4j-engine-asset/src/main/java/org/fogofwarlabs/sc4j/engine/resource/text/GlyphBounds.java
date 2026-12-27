package org.fogofwarlabs.sc4j.engine.resource.text;

/**
 * Holds the bounding box of a glyph's outline in font units, with y up from the baseline: the left and right edges from the pen and the
 * bottom and top edges from the baseline.
 */
public final class GlyphBounds {
    private final int left;
    private final int bottom;
    private final int right;
    private final int top;

    /**
     * Creates a {@link GlyphBounds} instance.
     *
     * @param left   the left edge from the pen
     * @param bottom the bottom edge above the baseline, negative below it
     * @param right  the right edge from the pen
     * @param top    the top edge above the baseline
     */
    public GlyphBounds(int left, int bottom, int right, int top) {
        this.left   = left;
        this.bottom = bottom;
        this.right  = right;
        this.top    = top;
    }

    /**
     * @return the left edge from the pen in font units
     */
    public int getLeft() {
        return this.left;
    }

    /**
     * @return the bottom edge above the baseline in font units, negative below it
     */
    public int getBottom() {
        return this.bottom;
    }

    /**
     * @return the right edge from the pen in font units
     */
    public int getRight() {
        return this.right;
    }

    /**
     * @return the top edge above the baseline in font units
     */
    public int getTop() {
        return this.top;
    }
}
