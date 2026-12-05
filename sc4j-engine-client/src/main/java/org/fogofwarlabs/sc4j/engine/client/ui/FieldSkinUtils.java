package org.fogofwarlabs.sc4j.engine.client.ui;

import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.text.Font;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.BoxStyle;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.jetbrains.annotations.NotNull;

/**
 * Draws the shared look of fields, the widgets that show entries or a text over a ground (text inputs, drop-down lists, lists and tables), from
 * the field style keys of {@link Widget}: the ground ({@link Widget#FIELD} or the fill colour), the mark of a selected entry
 * ({@link Widget#SELECTION} or the selection colour), the outline (the focus outline, or the frame without field box), the row height
 * ({@link Widget#ROW_HEIGHT}) and the text inset ({@link Widget#FIELD_PADDING}). A field widget's skin draws through it, so every field of a
 * theme looks alike.
 */
public final class FieldSkinUtils {
    private static final float DEFAULT_ROW_HEIGHT = 16;

    /**
     * Draws the ground of a field: the theme's field box, or its fill colour without one.
     *
     * @param canvas the canvas that draws
     * @param theme  the theme
     * @param x      the field's left edge on the canvas
     * @param y      the field's top edge on the canvas
     * @param width  the field's width
     * @param height the field's height
     */
    public static void drawBackground(@NotNull Canvas canvas, @NotNull Theme theme, float x, float y, float width, float height) {
        BoxStyle style = theme.find(Widget.FIELD);

        if (style != null) {
            style.draw(canvas, x, y, width, height);
        } else {
            canvas.fillRectangle(x, y, width, height, theme.getColor(Widget.FILL_COLOR));
        }
    }

    /**
     * Draws the mark of a selected entry of a list, a table or an open drop-down list: the theme's selection box, or its selection colour without
     * one.
     *
     * @param canvas the canvas that draws
     * @param theme  the theme
     * @param x      the entry's left edge on the canvas
     * @param y      the entry's top edge on the canvas
     * @param width  the entry's width
     * @param height the entry's height
     */
    public static void drawSelection(@NotNull Canvas canvas, @NotNull Theme theme, float x, float y, float width, float height) {
        BoxStyle style = theme.find(Widget.SELECTION);

        if (style != null) {
            style.draw(canvas, x, y, width, height);
        } else {
            canvas.fillRectangle(x, y, width, height, theme.getColor(Widget.SELECTION_COLOR));
        }
    }

    /**
     * Draws the outline of a field over its content: the focus outline while it is focused, and without field box the frame otherwise.
     *
     * @param canvas  the canvas that draws
     * @param theme   the theme
     * @param x       the field's left edge on the canvas
     * @param y       the field's top edge on the canvas
     * @param width   the field's width
     * @param height  the field's height
     * @param focused whether the field has the focus
     */
    public static void drawOutline(@NotNull Canvas canvas, @NotNull Theme theme, float x, float y, float width, float height, boolean focused) {
        if (focused) {
            canvas.drawRectangle(x, y, width, height, theme.getSize(Widget.FRAME_THICKNESS), theme.getColor(Widget.FOCUS_COLOR));
        } else if (theme.find(Widget.FIELD) == null) {
            canvas.drawRectangle(x, y, width, height, theme.getSize(Widget.FRAME_THICKNESS), theme.getColor(Widget.FRAME_COLOR));
        }
    }

    /**
     * Returns the height of one row of a list or an open drop-down list in a theme: the theme's {@link Widget#ROW_HEIGHT}, else the line height
     * of its font, else {@code 16}.
     *
     * @param theme the theme
     * @return the row height in logical units, at least {@code 1}
     */
    public static float getRowHeight(@NotNull Theme theme) {
        Float rowHeight = theme.find(Widget.ROW_HEIGHT);
        Font font = theme.find(Widget.FONT);

        if (rowHeight != null) {
            return Math.max(rowHeight, 1);
        }

        return font != null ? Math.max(font.getLineHeight(), 1) : DEFAULT_ROW_HEIGHT;
    }

    /**
     * Returns the distance of a field's text from its edges: the theme's field padding, at least a minimum.
     *
     * @param theme   the theme
     * @param minimum the smallest inset
     * @return the inset
     */
    public static float getInset(@NotNull Theme theme, float minimum) {
        return Math.max(minimum, theme.getSize(Widget.FIELD_PADDING));
    }

    private FieldSkinUtils() {
    }
}
