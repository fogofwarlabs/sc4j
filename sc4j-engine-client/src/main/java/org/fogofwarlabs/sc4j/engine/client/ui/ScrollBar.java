package org.fogofwarlabs.sc4j.engine.client.ui;

import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.ui.model.ScrollModel;
import org.fogofwarlabs.sc4j.engine.client.ui.model.ScrollPart;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.StyleKey;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.WidgetSkin;
import org.jetbrains.annotations.NotNull;

/**
 * Holds a value between a minimum and a maximum, as a scroll bar or a slider, on a {@link ScrollModel}: horizontal when the widget is wider
 * than high, with a square thumb as thick as the bar. A press on the track before or after the thumb moves the value by a page, a press on the
 * thumb drags it; the arrow keys and the wheel step the value by one, Page Up and Page Down move it by a page, Home and End go to the ends.
 * A value the user moves is reported ({@link #reportChanged}). Its look is the theme's {@link #SKIN}.
 */
public class ScrollBar extends Widget {
    /**
     * The look of scroll bars and sliders.
     */
    public static final @NotNull StyleKey<WidgetSkin<ScrollBar>> SKIN = StyleKey.of("scroll-bar-skin", ScrollBar::drawPlain);

    private static void drawPlain(@NotNull Canvas canvas, @NotNull Theme theme, @NotNull ScrollBar bar, float x, float y) {
        float width = bar.getWidth();
        float height = bar.getHeight();
        int frame = theme.getColor(bar.isFocused() ? FOCUS_COLOR : FRAME_COLOR);
        int thickness = bar.getThickness();
        int thumbOffset = bar.model.getThumbOffset(bar.getLength() - thickness);
        int thumbColor = theme.getColor(SELECTION_COLOR);

        canvas.fillRectangle(x, y, width, height, theme.getColor(FILL_COLOR));
        canvas.drawRectangle(x, y, width, height, theme.getSize(FRAME_THICKNESS), frame);

        if (bar.isHorizontal()) {
            canvas.fillRectangle(x + thumbOffset, y, thickness, thickness, thumbColor);
        } else {
            canvas.fillRectangle(x, y + thumbOffset, thickness, thickness, thumbColor);
        }
    }


    private final @NotNull ScrollModel model;

    private boolean valueChanged;

    /**
     * Creates a {@link ScrollBar} instance over {@code 0} to {@code 0} with a page of {@code 1}.
     */
    public ScrollBar() {
        this.model = new ScrollModel();

        this.valueChanged = false;
    }

    /**
     * @return the smallest value
     */
    public final int getMinimum() {
        return this.model.getMinimum();
    }

    /**
     * @return the largest value
     */
    public final int getMaximum() {
        return this.model.getMaximum();
    }

    /**
     * Sets the range and clamps the value into it.
     *
     * @param minimum the smallest value
     * @param maximum the largest value, at least the minimum
     */
    public final void setRange(int minimum, int maximum) {
        this.model.setRange(minimum, maximum);
    }

    /**
     * @return the value
     */
    public final int getValue() {
        return this.model.getValue();
    }

    /**
     * Sets the value.
     *
     * @param value the value, clamped to the range
     */
    public final void setValue(int value) {
        this.model.setValue(value);
    }

    /**
     * @return the step of a press on the track and of Page Up and Page Down
     */
    public final int getPage() {
        return this.model.getPage();
    }

    /**
     * Sets the step of a press on the track and of Page Up and Page Down.
     *
     * @param page the step
     */
    public final void setPage(int page) {
        this.model.setPage(page);
    }

    /**
     * @return {@code true} if the bar lies horizontally, {@code false} otherwise
     */
    public final boolean isHorizontal() {
        return this.getWidth() > this.getHeight();
    }

    /**
     * @return {@code true} always: a scroll bar takes presses
     */
    @Override
    public boolean isPressable() {
        return true;
    }

    /**
     * @return {@code true} always: a scroll bar takes the focus
     */
    @Override
    public boolean isFocusable() {
        return true;
    }

    /**
     * @return the bar's length along its direction
     */
    private int getLength() {
        return (int) (this.isHorizontal() ? this.getWidth() : this.getHeight());
    }

    /**
     * @return the bar's thickness across its direction, which is the thumb's length
     */
    private int getThickness() {
        return (int) (this.isHorizontal() ? this.getHeight() : this.getWidth());
    }


    /**
     * Called when a left press goes to the widget: the track pages, the thumb starts a drag.
     *
     * @param x the x relative to the widget
     * @param y the y relative to the widget
     * @return {@code false} always: the release reports what the press changed
     */
    @Override
    protected boolean onPressed(float x, float y) {
        float offset = this.isHorizontal() ? x : y;

        this.valueChanged = this.model.press(this.findPart(offset));

        if (this.model.isDragging()) {
            this.valueChanged |= this.dragTo(offset);
        }

        if (this.valueChanged) {
            this.reportChanged();
        }

        return false;
    }

    /**
     * Called when the pointer moves while the widget holds the press: a dragged thumb follows the pointer.
     *
     * @param x the x relative to the widget
     * @param y the y relative to the widget
     */
    @Override
    protected void onDragged(float x, float y) {
        float offset = this.isHorizontal() ? x : y;

        if (!this.model.isDragging()) {
            this.model.movePointer(this.findPart(offset));

            return;
        }

        if (this.dragTo(offset)) {
            this.valueChanged = true;

            this.reportChanged();
        }
    }

    private @NotNull ScrollPart findPart(float offset) {
        int thickness = this.getThickness();
        int travel = this.getLength() - thickness;

        // The bar has no step parts: the track runs from end to end.
        return this.model.findPart(offset, Float.NEGATIVE_INFINITY, Float.POSITIVE_INFINITY, this.model.getThumbOffset(travel), thickness);
    }

    private boolean dragTo(float offset) {
        int length = this.getLength();
        int thickness = this.getThickness();

        return this.model.dragTo(offset, 0, length - 1 - thickness / 2, thickness, length - thickness);
    }

    /**
     * Called when the press of the widget is released, on the widget or elsewhere: the held part lets go and a dragged thumb stops.
     *
     * @param x      the x relative to the widget
     * @param y      the y relative to the widget
     * @param inside {@code true} if the release lies on the widget (a press there would go to it), {@code false} if it lies elsewhere
     * @return {@code true} if the press changed the value, {@code false} otherwise
     */
    @Override
    protected boolean onReleased(float x, float y, boolean inside) {
        this.model.release();

        return this.valueChanged;
    }

    /**
     * Called when the layer drops the press of the widget without a release: the held part lets go and a dragged thumb stops.
     */
    @Override
    protected void onPressCanceled() {
        this.model.release();
    }

    /**
     * Activates the widget: a scroll bar reports no activation, so Enter reaches the layer's default widget.
     *
     * @return {@code false} always
     */
    @Override
    public boolean activate() {
        return false;
    }

    /**
     * Takes a key while the widget has the focus: the arrow keys step the value, Page Up and Page Down move it by a page, Home and End go to
     * the ends.
     *
     * @param key the key
     * @return {@code true} if the widget used the key, {@code false} to let the layer handle it
     */
    @Override
    public boolean handleKey(@NotNull UiKey key) {
        int value = this.model.getValue();

        switch (key) {
            case LEFT, UP -> this.model.setValue(value - 1);
            case RIGHT, DOWN -> this.model.setValue(value + 1);
            case PAGE_UP -> this.model.setValue(value - this.model.getPage());
            case PAGE_DOWN -> this.model.setValue(value + this.model.getPage());
            case HOME -> this.model.setValue(this.model.getMinimum());
            case END -> this.model.setValue(this.model.getMaximum());
            default -> {
                return false;
            }
        }

        this.reportChange(value);

        return true;
    }

    /**
     * Takes wheel steps while the widget is hovered or focused: steps the value.
     *
     * @param steps the steps, positive toward the end
     * @return {@code true} always
     */
    @Override
    public boolean handleWheel(int steps) {
        int value = this.model.getValue();

        this.model.setValue(value + steps);
        this.reportChange(value);

        return true;
    }

    private void reportChange(int previousValue) {
        if (this.model.getValue() != previousValue) {
            this.reportChanged();
        }
    }

    /**
     * Draws the widget itself through the theme's {@link #SKIN}.
     *
     * @param canvas the canvas that draws
     * @param theme  the theme
     * @param x      the widget's left edge on the canvas
     * @param y      the widget's top edge on the canvas
     */
    @Override
    protected void drawWidget(@NotNull Canvas canvas, @NotNull Theme theme, float x, float y) {
        theme.get(SKIN).draw(canvas, theme, this, x, y);
    }
}
