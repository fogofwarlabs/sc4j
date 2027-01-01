package org.fogofwarlabs.sc4j.engine.client.ui;

import org.fogofwarlabs.sc4j.engine.client.input.Hotkey;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.input.KeyModifier;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.StyleKey;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.WidgetSkin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Set;

/**
 * Holds a key the user sets by pressing it: a press on the field or Enter while it has the focus makes it wait, and the next press of a key
 * that is no modifier key sets the captured key ({@link #findCapturedKey}) to that key with the held Shift, Control, Alt and Super; Escape stops
 * the wait without a change. Backspace and Delete clear the captured key while the field does not wait. While it has the focus, the field takes
 * every typed character. User changes of the captured key are reported ({@link #reportChanged}).
 * <p>
 * The text is the captured key's text ({@link Hotkey#toString}), empty for none; the owner may show another text of the key
 * ({@link #setText}). Its look is the theme's {@link #SKIN}; the plain skin draws the field's box, the selection mark while the field waits,
 * and the text {@link #TEXT_INSET} from the edges.
 */
public class KeyCaptureField extends TextWidget {
    /**
     * The look of key capture fields.
     */
    public static final @NotNull StyleKey<WidgetSkin<KeyCaptureField>> SKIN = StyleKey.of("key-capture-field-skin", KeyCaptureField::drawPlain);
    /**
     * The least distance of a key capture field's text from its edges; a larger field padding wins.
     */
    public static final @NotNull StyleKey<Float> TEXT_INSET = StyleKey.of("key-capture-field-text-inset", 3f);

    /**
     * The modifiers a captured key holds: Shift, Control, Alt and Super.
     */
    private static final int CAPTURED_MODIFIERS = KeyModifier.SHIFT.getMask() | KeyModifier.CONTROL.getMask() | KeyModifier.ALT.getMask() |
                                                  KeyModifier.SUPER.getMask();
    private static final @NotNull Set<@NotNull Key> MODIFIER_KEYS = Set.of(Key.LEFT_SHIFT, Key.LEFT_CONTROL, Key.LEFT_ALT, Key.LEFT_SUPER,
                                                                           Key.RIGHT_SHIFT, Key.RIGHT_CONTROL, Key.RIGHT_ALT, Key.RIGHT_SUPER);

    private static final float TWICE = 2;

    private static void drawPlain(@NotNull Canvas canvas, @NotNull Theme theme, @NotNull KeyCaptureField field, float x, float y) {
        float width = field.getWidth();
        float height = field.getHeight();
        float inset = FieldSkinUtils.getInset(theme, theme.getSize(TEXT_INSET));

        FieldSkinUtils.drawBackground(canvas, theme, x, y, width, height);

        if (field.isWaiting()) {
            FieldSkinUtils.drawSelection(canvas, theme, x, y, width, height);
        }

        field.drawText(canvas, theme, field.getText(), x + inset, y, width - TWICE * inset, height, field.getTextColor(theme));
        FieldSkinUtils.drawOutline(canvas, theme, x, y, width, height, field.isFocused());
    }


    private @Nullable Hotkey capturedKey;
    private boolean waiting;

    /**
     * Creates a {@link KeyCaptureField} instance without a captured key, not waiting.
     */
    public KeyCaptureField() {
        super("");

        this.capturedKey = null;
        this.waiting     = false;
    }

    /**
     * @return the captured key, or {@code null} for none
     */
    public final @Nullable Hotkey findCapturedKey() {
        return this.capturedKey;
    }

    /**
     * Sets the captured key and shows its text, without a report.
     *
     * @param capturedKey the key, or {@code null} for none
     */
    public final void setCapturedKey(@Nullable Hotkey capturedKey) {
        this.capturedKey = capturedKey;

        this.setText(capturedKey != null ? capturedKey.toString() : "");
    }

    /**
     * @return {@code true} if the next key press sets the captured key, {@code false} otherwise
     */
    public final boolean isWaiting() {
        return this.waiting;
    }

    /**
     * @return {@code true} always: a key capture field takes presses
     */
    @Override
    public boolean isPressable() {
        return true;
    }

    /**
     * @return {@code true} always: a key capture field takes the focus
     */
    @Override
    public boolean isFocusable() {
        return true;
    }


    /**
     * Activates the widget: a released press or its hotkey makes the field wait for a key.
     *
     * @return {@code false} always: the field reports no activation
     */
    @Override
    public boolean activate() {
        this.waiting = true;

        return false;
    }

    /**
     * Takes the press of a key while the widget has the focus: while the field waits, a key that is no modifier key becomes the captured key with
     * the held modifiers and Escape stops the wait.
     *
     * @param key       the pressed key
     * @param modifiers the held modifiers, a mask of {@link KeyModifier} bits
     * @return {@code true} if the field waits, {@code false} otherwise
     */
    @Override
    public boolean handleKeyPressed(@NotNull Key key, int modifiers) {
        if (!this.waiting) {
            return false;
        }

        if (key == Key.UNKNOWN || MODIFIER_KEYS.contains(key)) {
            return true;
        }

        this.waiting = false;

        if (key != Key.ESCAPE) {
            this.setCapturedKey(Hotkey.of(key, modifiers & CAPTURED_MODIFIERS));
            this.reportChanged();
        }

        return true;
    }

    /**
     * Takes a key while the widget has the focus: Enter makes the field wait, Backspace and Delete clear the captured key; while the field waits
     * it takes every key.
     *
     * @param key the key
     * @return {@code true} if the widget used the key, {@code false} to let the layer handle it
     */
    @Override
    public boolean handleKey(@NotNull UiKey key) {
        if (this.waiting) {
            return true;
        }

        switch (key) {
            case ENTER -> this.waiting = true;
            case BACKSPACE, DELETE -> {
                boolean shown = this.capturedKey != null || !this.getText().isEmpty();

                this.setCapturedKey(null);

                if (shown) {
                    this.reportChanged();
                }
            }
            default -> {
                return false;
            }
        }

        return true;
    }

    /**
     * Takes a typed character while the widget has the focus: the field takes every character, so that no hotkey of another widget acts.
     *
     * @param codePoint the character
     * @return {@code true} always
     */
    @Override
    public boolean handleCharacter(int codePoint) {
        return true;
    }

    /**
     * Called when the widget loses the focus: the field stops waiting.
     */
    @Override
    protected void onFocusLost() {
        this.waiting = false;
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
