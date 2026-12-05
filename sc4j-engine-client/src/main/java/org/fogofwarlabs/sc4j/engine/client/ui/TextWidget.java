package org.fogofwarlabs.sc4j.engine.client.ui;

import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.text.Font;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds the state of a widget that shows a text and can be activated by the keyboard: its text and alignment, its hotkey and whether Enter
 * (the default widget) or Escape (the cancel widget) activates it. The base of the engine's labels, buttons, check boxes, drop-down lists and
 * text inputs; a widget without text, such as a panel, a list or a HUD widget, extends {@link Widget} directly.
 * <p>
 * A hotkey is a {@link Key}, the same type as the command card's hotkeys: a typed Latin letter, in either case, or digit activates the first
 * shown, enabled widget of its layer with that key ({@link #findHotkey}).
 */
public abstract class TextWidget extends Widget {
    private static final float HALF = 2;

    /**
     * Finds the hotkey a typed character stands for: the letter key of a Latin letter in either case, or the digit key of a digit.
     *
     * @param codePoint the typed character
     * @return the key, or {@code null} if the character stands for no hotkey
     */
    public static @Nullable Key findHotkey(int codePoint) {
        if (codePoint >= 'a' && codePoint <= 'z' || codePoint >= 'A' && codePoint <= 'Z') {
            return Key.ofLetter((char) codePoint);
        }

        if (codePoint >= '0' && codePoint <= '9') {
            return Key.ofDigit(codePoint - '0');
        }

        return null;
    }


    private @NotNull String text;
    private @NotNull TextAlignment textAlignment;

    private @Nullable Key hotkey;
    private boolean defaultWidget;
    private boolean cancelWidget;

    /**
     * Creates a {@link TextWidget} instance with a text: left aligned, without hotkey, neither the default nor the cancel widget.
     *
     * @param text the text the widget shows
     */
    protected TextWidget(@NotNull String text) {
        this.text          = text;
        this.textAlignment = TextAlignment.LEFT;

        this.hotkey        = null;
        this.defaultWidget = false;
        this.cancelWidget  = false;
    }

    /**
     * @return the text the widget shows
     */
    public final @NotNull String getText() {
        return this.text;
    }

    /**
     * Sets the text the widget shows.
     *
     * @param text the text
     */
    public void setText(@NotNull String text) {
        this.text = text;
    }

    /**
     * @return the horizontal alignment of the widget's text
     */
    public final @NotNull TextAlignment getTextAlignment() {
        return this.textAlignment;
    }

    /**
     * Sets the horizontal alignment of the widget's text.
     *
     * @param textAlignment the alignment
     */
    public final void setTextAlignment(@NotNull TextAlignment textAlignment) {
        this.textAlignment = textAlignment;
    }

    /**
     * Returns the key that activates the widget when its letter or digit is typed.
     *
     * @return the hotkey, or {@code null} for none
     */
    @Override
    public final @Nullable Key getHotkey() {
        return this.hotkey;
    }

    /**
     * Sets the key that activates the widget when its letter or digit is typed.
     *
     * @param hotkey the hotkey, a letter or digit key, or {@code null} for none
     */
    public final void setHotkey(@Nullable Key hotkey) {
        this.hotkey = hotkey;
    }

    /**
     * Returns whether Enter activates the widget when no focused widget takes it.
     *
     * @return {@code true} if Enter activates the widget when no focused widget takes it, {@code false} otherwise
     */
    @Override
    public final boolean isDefault() {
        return this.defaultWidget;
    }

    /**
     * Sets whether Enter activates the widget when no focused widget takes it.
     *
     * @param defaultWidget {@code true} for the default widget of its layer
     */
    public final void setDefault(boolean defaultWidget) {
        this.defaultWidget = defaultWidget;
    }

    /**
     * Returns whether Escape activates the widget.
     *
     * @return {@code true} if Escape activates the widget, {@code false} otherwise
     */
    @Override
    public final boolean isCancel() {
        return this.cancelWidget;
    }

    /**
     * Sets whether Escape activates the widget.
     *
     * @param cancelWidget {@code true} for the cancel widget of its layer
     */
    public final void setCancel(boolean cancelWidget) {
        this.cancelWidget = cancelWidget;
    }

    /**
     * Returns the text colour of the widget's state: disabled, hovered or plain.
     *
     * @param theme the theme
     * @return the packed text colour
     */
    public final int getTextColor(@NotNull Theme theme) {
        if (!this.isEnabled()) {
            return theme.getColor(DISABLED_TEXT_COLOR);
        }

        return theme.getColor(this.isHovered() ? HIGHLIGHT_TEXT_COLOR : TEXT_COLOR);
    }


    /**
     * Draws a text in an area of the widget, vertically centred and aligned as the widget's text alignment says, in the theme's font.
     *
     * @param canvas the canvas
     * @param theme  the theme
     * @param text   the one-line text
     * @param x      the left edge of the area
     * @param y      the top edge of the area
     * @param width  the width of the area
     * @param height the height of the area
     * @param color  the packed text colour
     */
    public final void drawText(@NotNull Canvas canvas, @NotNull Theme theme, @NotNull String text,
                               float x, float y, float width, float height, int color) {
        Font font = theme.get(FONT);
        float textWidth = font.measure(text);
        float left = switch (this.textAlignment) {
            case LEFT -> x;
            case CENTER -> x + (width - textWidth) / HALF;
            case RIGHT -> x + width - textWidth;
        };

        font.draw(canvas, text, left, y + (height - font.getLineHeight()) / HALF, color);
    }
}
