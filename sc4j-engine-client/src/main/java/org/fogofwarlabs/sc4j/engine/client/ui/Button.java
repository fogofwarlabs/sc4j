package org.fogofwarlabs.sc4j.engine.client.ui;

import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.render.PictureRenderer;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Pushes: a released press, Enter while focused or its hotkey activates it, and its {@link Listener} hears it. A button may instead activate on
 * the press itself ({@link #setPressActivated}), as a HUD button does. It shows its {@link Icon} when it has one, else its text.
 * <p>
 * A selected button, for example the chosen tab of a row of tabs ({@link #setSelected}), stays drawn selected and takes no press and no focus. A
 * latched button ({@link #setLatched}), for example the command whose target is awaited, is drawn pressed. An unavailable button
 * ({@link #setAvailable}) is drawn disabled but still takes presses, so a press can tell why it does nothing.
 * <p>
 * Its look is the theme's {@link #SKIN}; the plain skin draws the button boxes of its style key ({@link #getStyleKey}, by default {@link #STYLE})
 * with the focus outline when focused, else the fill and frame colours.
 */
public class Button extends TextWidget {
    /**
     * The boxes of dialog buttons in their states, or none for the fill and frame colours.
     */
    public static final @NotNull StyleKey<ButtonStyle> STYLE = StyleKey.of("button", null);
    /**
     * The distance of a button's icon from its edges.
     */
    public static final @NotNull StyleKey<Float> ICON_INSET = StyleKey.of("button-icon-inset", 3f);
    /**
     * The distance of a left or right aligned text from the button's edges.
     */
    public static final @NotNull StyleKey<Float> TEXT_INSET = StyleKey.of("button-text-inset", 6f);
    /**
     * The look of buttons.
     */
    public static final @NotNull StyleKey<WidgetSkin<Button>> SKIN = StyleKey.of("button-skin", Button::drawPlain);

    /**
     * Hears the activations of one button.
     */
    @FunctionalInterface
    public interface Listener {
        /**
         * Called when the button is activated.
         *
         * @param button    the button
         * @param modifiers the modifier mask of the input that activated it, {@code 0} for none
         */
        void onActivated(@NotNull Button button, int modifiers);
    }

    private static void drawPlain(@NotNull Canvas canvas, @NotNull Theme theme, @NotNull Button button, float x, float y) {
        ButtonStyle style = theme.find(button.styleKey);
        float width = button.getWidth();
        float height = button.getHeight();
        boolean shownEnabled = button.isEnabled() && button.available;
        boolean shownPressed = button.isPressed() || button.latched;

        if (style != null) {
            BoxStyle box = button.selected ? style.getSelected() : style.findStyle(shownEnabled, shownPressed, button.isHovered());

            box.draw(canvas, x, y, width, height);

            if (button.isFocused()) {
                canvas.drawRectangle(x, y, width, height, theme.getSize(FRAME_THICKNESS), theme.getColor(FOCUS_COLOR));
            }
        } else {
            StyleKey<Integer> fill = shownPressed ? PRESSED_FILL_COLOR : FILL_COLOR;
            StyleKey<Integer> frame = button.isFocused() ? FOCUS_COLOR : FRAME_COLOR;

            canvas.fillRectangle(x, y, width, height, theme.getColor(button.selected ? SELECTION_COLOR : fill));
            canvas.drawRectangle(x, y, width, height, theme.getSize(FRAME_THICKNESS), theme.getColor(frame));
        }

        Icon shownIcon = button.icon;

        if (shownIcon != null) {
            float inset = theme.getSize(ICON_INSET);
            int color = shownEnabled ? PictureRenderer.OPAQUE_WHITE : theme.getColor(DISABLED_TEXT_COLOR);

            shownIcon.draw(canvas, x + inset, y + inset, width - 2 * inset, height - 2 * inset, button.iconTeamColor, color);

            return;
        }

        float inset = theme.getSize(TEXT_INSET);
        int color;

        if (!shownEnabled) {
            color = theme.getColor(DISABLED_TEXT_COLOR);
        } else {
            color = theme.getColor(button.selected || button.isHovered() ? HIGHLIGHT_TEXT_COLOR : TEXT_COLOR);
        }

        canvas.setClip((int) x, (int) y, (int) width, (int) height);
        button.drawText(canvas, theme, button.getText(), x + inset, y, width - 2 * inset, height, color);
        canvas.setClip(0, 0, -1, -1);
    }


    private @NotNull StyleKey<ButtonStyle> styleKey;

    private @Nullable Listener listener;
    private boolean pressActivated;

    private boolean selected;
    private boolean latched;
    private boolean available;

    private @Nullable Icon icon;
    private int iconTeamColor;

    /**
     * Creates a {@link Button} instance with a text.
     *
     * @param text the text
     */
    public Button(@NotNull String text) {
        super(text);

        this.styleKey = STYLE;

        this.listener       = null;
        this.pressActivated = false;

        this.selected  = false;
        this.latched   = false;
        this.available = true;

        this.icon          = null;
        this.iconTeamColor = PictureRenderer.NO_TEAM_COLOR;
    }

    /**
     * @return the style of the button boxes the plain skin draws
     */
    public final @NotNull StyleKey<ButtonStyle> getStyleKey() {
        return this.styleKey;
    }

    /**
     * Sets the style of the button boxes the plain skin draws, for example the HUD's command buttons apart from dialog buttons.
     *
     * @param styleKey the style
     */
    public final void setStyleKey(@NotNull StyleKey<ButtonStyle> styleKey) {
        this.styleKey = styleKey;
    }

    /**
     * Sets the listener of the button's activations.
     *
     * @param listener the listener, or {@code null} for none
     */
    public final void setListener(@Nullable Listener listener) {
        this.listener = listener;
    }

    /**
     * @return {@code true} if the press itself activates the button, {@code false} if its release does
     */
    public final boolean isPressActivated() {
        return this.pressActivated;
    }

    /**
     * Sets whether the press itself activates the button, as on a HUD, or its release on the button, as in a dialog.
     *
     * @param pressActivated {@code true} to activate on the press
     */
    public final void setPressActivated(boolean pressActivated) {
        this.pressActivated = pressActivated;
    }

    /**
     * @return {@code true} if the button is selected, for example the chosen tab, {@code false} otherwise
     */
    public final boolean isSelected() {
        return this.selected;
    }

    /**
     * Sets whether the button is selected: a selected button stays drawn selected and takes no press.
     *
     * @param selected whether the button is selected
     */
    public final void setSelected(boolean selected) {
        this.selected = selected;
    }

    /**
     * @return {@code true} if the button is drawn pressed while not held, {@code false} otherwise
     */
    public final boolean isLatched() {
        return this.latched;
    }

    /**
     * Sets whether the button is drawn pressed while not held, for example the command whose target is awaited.
     *
     * @param latched whether the button is latched
     */
    public final void setLatched(boolean latched) {
        this.latched = latched;
    }

    /**
     * @return {@code true} if the button is drawn available, {@code false} if it is drawn disabled while it still takes presses
     */
    public final boolean isAvailable() {
        return this.available;
    }

    /**
     * Sets whether the button is drawn available; an unavailable button is drawn disabled but still takes presses.
     *
     * @param available whether the button is available
     */
    public final void setAvailable(boolean available) {
        this.available = available;
    }

    /**
     * @return the icon the button shows instead of its text, or {@code null}
     */
    public final @Nullable Icon getIcon() {
        return this.icon;
    }

    /**
     * Sets the icon the button shows instead of its text.
     *
     * @param icon the icon, or {@code null} to show the text
     */
    public final void setIcon(@Nullable Icon icon) {
        this.icon = icon;
    }

    /**
     * @return the team colour of the icon, packed {@code 0xRRGGBB}, or {@link PictureRenderer#NO_TEAM_COLOR}
     */
    public final int getIconTeamColor() {
        return this.iconTeamColor;
    }

    /**
     * Sets the team colour of an icon with a team colour mask, for example a portrait in its owner's colour.
     *
     * @param iconTeamColor the team colour, packed {@code 0xRRGGBB}, or {@link PictureRenderer#NO_TEAM_COLOR}
     */
    public final void setIconTeamColor(int iconTeamColor) {
        this.iconTeamColor = iconTeamColor;
    }

    /**
     * @return {@code true} if the button is not selected (a button takes presses), {@code false} otherwise
     */
    @Override
    public boolean isPressable() {
        return !this.selected;
    }

    /**
     * @return {@code true} if the button is not selected and activates on its release (a dialog button takes the focus), {@code false} otherwise
     */
    @Override
    public boolean isFocusable() {
        return !this.selected && !this.pressActivated;
    }


    /**
     * Called when a left press goes to the widget: a press-activated button activates.
     *
     * @param x the x relative to the widget
     * @param y the y relative to the widget
     * @return {@code true} if the button activates on its press, {@code false} otherwise
     */
    @Override
    protected boolean onPressed(float x, float y) {
        return this.pressActivated && this.activate();
    }

    /**
     * Called when the press of the widget is released, on the widget or elsewhere: a release on the button activates it, and a button activated
     * by its press reports nothing more.
     *
     * @param x      the x relative to the widget
     * @param y      the y relative to the widget
     * @param inside {@code true} if the release lies on the widget (a press there would go to it), {@code false} if it lies elsewhere
     * @return {@code true} if a release on the button activates it (the layer reports it), {@code false} otherwise
     */
    @Override
    protected boolean onReleased(float x, float y, boolean inside) {
        return inside && !this.pressActivated && this.activate();
    }

    /**
     * Activates the widget: a released press, Enter on the focused widget or its hotkey. The listener hears it.
     *
     * @return {@code true} always: the layer reports the activation
     */
    @Override
    public boolean activate() {
        Listener current = this.listener;
        UiLayer layer = this.getLayer();

        if (current != null) {
            current.onActivated(this, layer != null ? layer.getModifiers() : 0);
        }

        return true;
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
