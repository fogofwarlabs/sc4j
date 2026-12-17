package org.fogofwarlabs.sc4j.engine.client.ui.theme;

import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.jetbrains.annotations.NotNull;

/**
 * Draws a box into a rectangle, such as the background and frame of a panel or a button.
 */
public interface BoxStyle {
    /**
     * Draws the box.
     *
     * @param canvas the canvas, between its begin and end
     * @param x      the left coordinate
     * @param y      the top coordinate
     * @param width  the width
     * @param height the height
     */
    void draw(@NotNull Canvas canvas, float x, float y, float width, float height);
}
