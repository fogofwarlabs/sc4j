package org.fogofwarlabs.sc4j.engine.client.ui;

import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Places the shown children one after another in a row or a column, in child order: each keeps its own length along the line and fills the
 * container's inside less the padding across it, with a gap between children.
 */
public final class LinearLayout implements Layout {
    /**
     * Names the direction of the line.
     */
    public enum Direction {
        /**
         * A row from left to right.
         */
        ROW,
        /**
         * A column from top to bottom.
         */
        COLUMN
    }

    private final @NotNull Direction direction;

    private final float padding;
    private final float gap;

    /**
     * Creates a {@link LinearLayout} instance.
     *
     * @param direction the direction of the line
     * @param padding   the distance of the children from the container's edges
     * @param gap       the distance between children
     */
    public LinearLayout(@NotNull Direction direction, float padding, float gap) {
        this.direction = direction;

        this.padding = padding;
        this.gap     = gap;
    }

    /**
     * @return the direction of the line
     */
    public @NotNull Direction getDirection() {
        return this.direction;
    }


    /**
     * Sets the bounds of the container's children.
     *
     * @param container the container
     */
    @Override
    public void arrange(@NotNull Container container) {
        List<Widget> children = container.getChildren();
        boolean row = this.direction == Direction.ROW;
        float across = Math.max((row ? container.getHeight() : container.getWidth()) - 2 * this.padding, 0);
        float offset = this.padding;

        for (int index = 0; index < children.size(); index++) {
            Widget child = children.get(index);

            if (!child.isVisible()) {
                continue;
            }

            if (row) {
                child.setBounds(offset, this.padding, child.getWidth(), across);
                offset += child.getWidth() + this.gap;
            } else {
                child.setBounds(this.padding, offset, across, child.getHeight());
                offset += child.getHeight() + this.gap;
            }
        }
    }
}
