package org.fogofwarlabs.sc4j.engine.client.ui;

import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.ui.model.ScrollModel;
import org.fogofwarlabs.sc4j.engine.client.ui.model.ScrollPart;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.StyleKey;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.WidgetSkin;
import org.jetbrains.annotations.NotNull;

/**
 * Holds a whole number between a minimum and a maximum in steps, as a horizontal slider over a {@link ScrollModel} of its stops: the minimum,
 * every step above it, and the maximum. A press on the track before or after the thumb moves the value by one stop, a press on the thumb drags
 * it; Left and Right and the wheel step the value by one stop, Home and End go to the ends. User changes of the value are reported
 * ({@link #reportChanged}).
 * <p>
 * Its look is the theme's {@link #SKIN}; the plain skin draws a thin track across the middle and the thumb, {@link #THUMB_WIDTH} wide, over the
 * slider's height.
 */
public class Slider extends Widget {
    /**
     * The look of sliders.
     */
    public static final @NotNull StyleKey<WidgetSkin<Slider>> SKIN = StyleKey.of("slider-skin", Slider::drawPlain);
    /**
     * The width of a slider's thumb.
     */
    public static final @NotNull StyleKey<Float> THUMB_WIDTH = StyleKey.of("slider-thumb-width", 8f);
    /**
     * The height of the track the plain skin draws.
     */
    public static final @NotNull StyleKey<Float> TRACK_HEIGHT = StyleKey.of("slider-track-height", 4f);

    private static final float HALF = 2;

    private static void drawPlain(@NotNull Canvas canvas, @NotNull Theme theme, @NotNull Slider slider, float x, float y) {
        float width = slider.getWidth();
        float height = slider.getHeight();
        float trackHeight = Math.min(theme.getSize(TRACK_HEIGHT), height);
        float trackTop = y + (height - trackHeight) / HALF;
        float thumbWidth = slider.getThumbWidth(theme);
        int thumbColor = theme.getColor(slider.isEnabled() ? SELECTION_COLOR : DISABLED_TEXT_COLOR);

        canvas.fillRectangle(x, trackTop, width, trackHeight, theme.getColor(FILL_COLOR));
        FieldSkinUtils.drawFrame(canvas, x, trackTop, width, trackHeight, theme.getSize(FRAME_THICKNESS), theme.getColor(FRAME_COLOR));
        canvas.fillRectangle(x + slider.getThumbOffset(), y, thumbWidth, height, thumbColor);

        if (slider.isFocused()) {
            FieldSkinUtils.drawFrame(canvas, x, y, width, height, theme.getSize(FRAME_THICKNESS), theme.getColor(FOCUS_COLOR));
        }
    }


    private final @NotNull ScrollModel model;

    private int minimum;
    private int maximum;
    private int step;

    private boolean valueChanged;

    /**
     * Creates a {@link Slider} instance over {@code 0} to {@code 0} in steps of {@code 1}.
     */
    public Slider() {
        this.model = new ScrollModel();

        this.minimum = 0;
        this.maximum = 0;
        this.step    = 1;

        this.valueChanged = false;
    }

    /**
     * @return the smallest value
     */
    public final int getMinimum() {
        return this.minimum;
    }

    /**
     * @return the largest value
     */
    public final int getMaximum() {
        return this.maximum;
    }

    /**
     * Sets the range and moves the value to the stop nearest to it.
     *
     * @param minimum the smallest value
     * @param maximum the largest value, at least the minimum
     */
    public final void setRange(int minimum, int maximum) {
        int value = this.getValue();

        this.minimum = minimum;
        this.maximum = Math.max(minimum, maximum);

        this.arrangeStops(value);
    }

    /**
     * @return the distance between two stops below the maximum
     */
    public final int getStep() {
        return this.step;
    }

    /**
     * Sets the distance between two stops below the maximum and moves the value to the stop nearest to it.
     *
     * @param step the distance, at least {@code 1}
     */
    public final void setStep(int step) {
        int value = this.getValue();

        this.step = Math.max(step, 1);

        this.arrangeStops(value);
    }

    /**
     * @return the number of stops: the minimum, every step above it below the maximum, and the maximum
     */
    public final int getStopCount() {
        return this.model.getMaximum() + 1;
    }

    /**
     * @return the value, one of the stops
     */
    public final int getValue() {
        return this.toValue(this.model.getValue());
    }

    /**
     * Sets the value.
     *
     * @param value the value, moved to the nearest stop
     */
    public final void setValue(int value) {
        this.model.setValue(this.findStop(value));
    }

    /**
     * Returns the left edge of the thumb relative to the slider in its theme: the thumb, {@link #THUMB_WIDTH} wide, travels the slider's width.
     *
     * @return the thumb's left edge relative to the slider
     */
    public final int getThumbOffset() {
        return this.model.getThumbOffset(this.getTravel());
    }

    /**
     * @return {@code true} always: a slider takes presses
     */
    @Override
    public boolean isPressable() {
        return true;
    }

    /**
     * @return {@code true} always: a slider takes the focus
     */
    @Override
    public boolean isFocusable() {
        return true;
    }

    private float getThumbWidth(@NotNull Theme theme) {
        return Math.min(theme.getSize(THUMB_WIDTH), this.getWidth());
    }

    /**
     * @return the distance the thumb travels: the slider's width less the thumb's
     */
    private int getTravel() {
        return (int) (this.getWidth() - this.getThumbWidth(this.getTheme()));
    }


    /**
     * Called when a left press goes to the widget: the track moves the value by one stop, the thumb starts a drag.
     *
     * @param x the x relative to the widget
     * @param y the y relative to the widget
     * @return {@code false} always: the release reports what the press changed
     */
    @Override
    protected boolean onPressed(float x, float y) {
        this.valueChanged = this.model.press(this.findPart(x));

        if (this.model.isDragging()) {
            this.valueChanged |= this.dragTo(x);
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
        if (!this.model.isDragging()) {
            this.model.movePointer(this.findPart(x));

            return;
        }

        if (this.dragTo(x)) {
            this.valueChanged = true;

            this.reportChanged();
        }
    }

    private @NotNull ScrollPart findPart(float x) {
        int thumbWidth = (int) this.getThumbWidth(this.getTheme());

        // The slider has no step parts: the track runs from end to end.
        return this.model.findPart(x, Float.NEGATIVE_INFINITY, Float.POSITIVE_INFINITY, this.getThumbOffset(), thumbWidth);
    }

    private boolean dragTo(float x) {
        int width = (int) this.getWidth();
        int thumbWidth = (int) this.getThumbWidth(this.getTheme());

        return this.model.dragTo(x, 0, width - 1 - thumbWidth / 2, thumbWidth, width - thumbWidth);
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
    protected void onPressCancelled() {
        this.model.release();
    }

    /**
     * Activates the widget: a slider reports no activation.
     *
     * @return {@code false} always
     */
    @Override
    public boolean activate() {
        return false;
    }

    /**
     * Takes a key while the widget has the focus: Left and Right step the value by one stop, Home and End go to the ends.
     *
     * @param key the key
     * @return {@code true} if the widget used the key, {@code false} to let the layer handle it
     */
    @Override
    public boolean handleKey(@NotNull UiKey key) {
        int stop = this.model.getValue();

        switch (key) {
            case LEFT -> this.model.setValue(stop - 1);
            case RIGHT -> this.model.setValue(stop + 1);
            case HOME -> this.model.setValue(this.model.getMinimum());
            case END -> this.model.setValue(this.model.getMaximum());
            default -> {
                return false;
            }
        }

        this.reportChange(stop);

        return true;
    }

    /**
     * Takes wheel steps while the widget is hovered or focused: steps the value by one stop per wheel step.
     *
     * @param steps the steps, positive toward the end
     * @return {@code true} always
     */
    @Override
    public boolean handleWheel(int steps) {
        int stop = this.model.getValue();

        this.model.setValue(stop + steps);
        this.reportChange(stop);

        return true;
    }

    private void reportChange(int previousStop) {
        if (this.model.getValue() != previousStop) {
            this.reportChanged();
        }
    }

    /**
     * Sets the stops of the range and the step and moves the value to the stop nearest to it.
     */
    private void arrangeStops(int value) {
        int span = this.maximum - this.minimum;
        int lastStop = (span + this.step - 1) / this.step;

        this.model.setRange(0, lastStop);
        this.model.setValue(this.findStop(value));
    }

    /**
     * Returns the stop nearest to a value: the lower stop on a tie.
     */
    private int findStop(int value) {
        int lastStop = this.model.getMaximum();
        int clamped = Math.clamp(value, this.minimum, this.maximum);
        int lower = Math.min((clamped - this.minimum) / this.step, lastStop);
        int upper = Math.min(lower + 1, lastStop);

        return clamped - this.toValue(lower) <= this.toValue(upper) - clamped ? lower : upper;
    }

    private int toValue(int stop) {
        return Math.min(this.minimum + stop * this.step, this.maximum);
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
