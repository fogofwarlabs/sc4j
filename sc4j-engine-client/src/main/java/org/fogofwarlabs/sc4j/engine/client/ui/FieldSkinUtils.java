package org.fogofwarlabs.sc4j.engine.client.ui;

import org.fogofwarlabs.sc4j.engine.client.host.TextComposition;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.text.Font;
import org.fogofwarlabs.sc4j.engine.client.ui.model.TextEditModel;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.BoxStyle;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.jetbrains.annotations.NotNull;

/**
 * Draws the frames and lines of skins, which stay visible when a logical unit is less than a pixel, and the shared look of fields (text inputs,
 * drop-down lists, lists and tables) from the field style keys of {@link Widget}: the ground, the mark of a selected entry and the outline. It
 * also gives the row height and the text inset of fields and draws an edited line with its selection and composition.
 * <p>
 * A frame or a line lies on whole pixels of the surface ({@link Canvas#getPixelScaleX}, {@link Canvas#getPixelScaleY}): the pixels whose centers
 * its rectangle covers, at least one across and one down. The pixel scale does not follow a transform of the canvas, so under one only the least
 * thickness of a pixel before the transform holds.
 */
public final class FieldSkinUtils {
    /**
     * The width of the caret of an edited line in logical units.
     */
    public static final float CARET_WIDTH = 1;

    private static final float UNDERLINE_HEIGHT = 1;
    private static final float DEFAULT_ROW_HEIGHT = 16;
    private static final float HALF = 2;
    /**
     * The distance of a pixel's center from its edges in pixels.
     */
    private static final float PIXEL_CENTER = 0.5f;

    /**
     * Draws a rectangle outline inside the rectangle on whole pixels of the surface. The four sides are equally thick on each axis, at least one
     * pixel.
     *
     * @param canvas    the canvas that draws
     * @param x         the rectangle's left edge on the canvas
     * @param y         the rectangle's top edge on the canvas
     * @param width     the rectangle's width, {@code 0} for no outline
     * @param height    the rectangle's height, {@code 0} for no outline
     * @param thickness the thickness of the sides, {@code 0} for no outline
     * @param color     the packed colour
     */
    public static void drawFrame(@NotNull Canvas canvas, float x, float y, float width, float height, float thickness, int color) {
        if (width <= 0 || height <= 0 || thickness <= 0) {
            return;
        }

        float scaleX = canvas.getPixelScaleX();
        float scaleY = canvas.getPixelScaleY();
        int left = findFirstPixel(x, width, scaleX);
        int top = findFirstPixel(y, height, scaleY);
        int right = findPixelEnd(left, x + width, scaleX);
        int bottom = findPixelEnd(top, y + height, scaleY);
        int sideWidth = Math.clamp(Math.round(thickness * scaleX), 1, right - left);
        int sideHeight = Math.clamp(Math.round(thickness * scaleY), 1, bottom - top);
        int innerLeft = left + sideWidth;
        int innerTop = top + sideHeight;
        int innerRight = Math.max(innerLeft, right - sideWidth);
        int innerBottom = Math.max(innerTop, bottom - sideHeight);

        fillPixels(canvas, left, top, right, innerTop, color);
        fillPixels(canvas, left, innerBottom, right, bottom, color);
        fillPixels(canvas, left, innerTop, innerLeft, innerBottom, color);
        fillPixels(canvas, innerRight, innerTop, right, innerBottom, color);
    }

    /**
     * Draws a horizontal or vertical line on whole pixels of the surface, at least one pixel thick.
     *
     * @param canvas the canvas that draws
     * @param x      the line's left edge on the canvas
     * @param y      the line's top edge on the canvas
     * @param width  the line's width, {@code 0} for no line
     * @param height the line's height, {@code 0} for no line
     * @param color  the packed colour
     */
    public static void drawLine(@NotNull Canvas canvas, float x, float y, float width, float height, int color) {
        if (width <= 0 || height <= 0) {
            return;
        }

        float scaleX = canvas.getPixelScaleX();
        float scaleY = canvas.getPixelScaleY();
        int left = findFirstPixel(x, width, scaleX);
        int top = findFirstPixel(y, height, scaleY);

        fillPixels(canvas, left, top, findPixelEnd(left, x + width, scaleX), findPixelEnd(top, y + height, scaleY), color);
    }

    /**
     * Returns the first pixel whose center a length covers, or the pixel the length's center lies in if it covers none.
     */
    private static int findFirstPixel(float start, float length, float pixelScale) {
        int first = (int) Math.ceil(start * pixelScale - PIXEL_CENTER);
        int end = (int) Math.ceil((start + length) * pixelScale - PIXEL_CENTER);

        return first < end ? first : (int) Math.floor((start + length / HALF) * pixelScale);
    }

    /**
     * Returns the pixel after the last one whose center a length covers, at least the pixel after its first one.
     */
    private static int findPixelEnd(int first, float end, float pixelScale) {
        return Math.max(first + 1, (int) Math.ceil(end * pixelScale - PIXEL_CENTER));
    }

    private static void fillPixels(@NotNull Canvas canvas, int left, int top, int right, int bottom, int color) {
        if (left >= right || top >= bottom) {
            return;
        }

        float scaleX = canvas.getPixelScaleX();
        float scaleY = canvas.getPixelScaleY();

        canvas.fillRectangle(left / scaleX, top / scaleY, (right - left) / scaleX, (bottom - top) / scaleY, color);
    }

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
            drawFrame(canvas, x, y, width, height, theme.getSize(Widget.FRAME_THICKNESS), theme.getColor(Widget.FOCUS_COLOR));
        } else if (theme.find(Widget.FIELD) == null) {
            drawFrame(canvas, x, y, width, height, theme.getSize(Widget.FRAME_THICKNESS), theme.getColor(Widget.FRAME_COLOR));
        }
    }

    /**
     * Draws an edited line from one of its characters on: the ground of its selection, its text with the composition of the input method, and a
     * line under the composition. Does not draw the caret; the caller draws it {@link #CARET_WIDTH} wide at the returned position.
     *
     * @param canvas         the canvas that draws
     * @param font           the font of the line
     * @param model          the edited line
     * @param first          the first drawn character, a UTF-16 index of the shown text ({@link TextEditModel#getShownText}), at most its caret
     * @param x              the left edge of the first drawn character
     * @param y              the top of the line
     * @param color          the packed colour of the text
     * @param selectionColor the packed colour of the selection's ground, transparent for none
     * @return the left edge of the caret
     */
    public static float drawEditedText(@NotNull Canvas canvas, @NotNull Font font, @NotNull TextEditModel model, int first, float x, float y,
                                       int color, int selectionColor) {
        String shown = model.getShownText();
        int selectionStart = Math.max(first, model.getSelectionStart());
        int selectionEnd = model.getSelectionEnd();
        TextComposition composition = model.findComposition();

        if (selectionStart < selectionEnd) {
            float left = font.measure(shown.substring(first, selectionStart));
            float right = font.measure(shown.substring(first, selectionEnd));

            canvas.fillRectangle(x + left, y, right - left, font.getLineHeight(), selectionColor);
        }

        font.draw(canvas, shown.substring(first), x, y, color);

        if (composition != null) {
            int start = Math.max(first, model.getCaret());
            float left = font.measure(shown.substring(first, start));
            float right = font.measure(shown.substring(first, model.getCaret() + composition.getText().length()));

            canvas.fillRectangle(x + left, y + font.getLineHeight() - UNDERLINE_HEIGHT, right - left, UNDERLINE_HEIGHT, color);
        }

        return x + font.measure(shown.substring(first, model.getShownCaret()));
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
