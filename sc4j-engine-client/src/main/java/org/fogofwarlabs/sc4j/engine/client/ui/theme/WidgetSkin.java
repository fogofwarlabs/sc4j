package org.fogofwarlabs.sc4j.engine.client.ui.theme;

import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.jetbrains.annotations.NotNull;

/**
 * Draws one widget class: a theme gives the skin of each widget class under the class's skin key, so a game replaces the whole look of a
 * widget (for example a native button) without subclassing it. A skin reads the widget's state (hovered, pressed, focused, enabled, text,
 * model) and the theme's other styles.
 *
 * @param <W> the widget class
 */
@FunctionalInterface
public interface WidgetSkin<W> {
    /**
     * Draws the widget itself, without its children.
     *
     * @param canvas the canvas that draws, between its begin and end
     * @param theme  the theme the widget draws in
     * @param widget the widget
     * @param x      the widget's left edge on the canvas
     * @param y      the widget's top edge on the canvas
     */
    void draw(@NotNull Canvas canvas, @NotNull Theme theme, @NotNull W widget, float x, float y);

    /**
     * Draws the part of the widget shown over all widgets of its layer, for example an open list; called after every widget is drawn. The
     * default draws nothing.
     *
     * @param canvas the canvas that draws, between its begin and end
     * @param theme  the theme the widget draws in
     * @param widget the widget
     * @param x      the widget's left edge on the canvas
     * @param y      the widget's top edge on the canvas
     */
    default void drawOverlay(@NotNull Canvas canvas, @NotNull Theme theme, @NotNull W widget, float x, float y) {
    }
}
