package org.fogofwarlabs.sc4j.engine.client.ui;

import org.fogofwarlabs.sc4j.engine.client.host.TextComposition;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.text.Font;
import org.fogofwarlabs.sc4j.engine.client.ui.model.TextEditKey;
import org.fogofwarlabs.sc4j.engine.client.ui.model.TextEditModel;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.StyleKey;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.WidgetSkin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Edits a one-line text through a {@link TextEditModel}: typed characters insert at the cursor, Backspace and Delete remove around it, Left,
 * Right, Home and End move it, each over a whole code point. A press focuses the input. Its maximum length limits the text in code points. While
 * it has the focus the input method composes text into it ({@link #isTextInput}): the composition shows underlined at the cursor until it is
 * committed, and losing the focus forgets it. An edit of the user is reported ({@link #reportChanged}). Its look is the theme's {@link #SKIN}.
 */
public class TextInput extends TextWidget {
    /**
     * The look of text inputs.
     */
    public static final @NotNull StyleKey<WidgetSkin<TextInput>> SKIN = StyleKey.of("text-input-skin", TextInput::drawPlain);

    private static final int FIRST_PRINTABLE = 0x20;

    private static final float TEXT_INSET = 3;
    private static final float CURSOR_WIDTH = 1;
    private static final float UNDERLINE_HEIGHT = 1;
    private static final float HALF = 2;

    private static void drawPlain(@NotNull Canvas canvas, @NotNull Theme theme, @NotNull TextInput input, float x, float y) {
        Font font = theme.get(FONT);
        float width = input.getWidth();
        float height = input.getHeight();
        int color = theme.getColor(input.isEnabled() ? TEXT_COLOR : DISABLED_TEXT_COLOR);
        float inset = FieldSkinUtils.getInset(theme, TEXT_INSET);
        float textTop = y + (height - font.getLineHeight()) / HALF;
        String text = input.getText();
        int cursor = input.getCursor();
        TextComposition composition = input.getComposition();
        String shown = composition == null ? text : text.substring(0, cursor) + composition.getText() + text.substring(cursor);
        int shownCursor = composition == null ? cursor : cursor + composition.getCursor();

        FieldSkinUtils.drawBackground(canvas, theme, x, y, width, height);
        canvas.setClip((int) (x + inset), (int) y, (int) (width - 2 * inset), (int) height);
        font.draw(canvas, shown, x + inset, textTop, color);

        if (composition != null) {
            float compositionLeft = x + inset + font.measure(text.substring(0, cursor));

            canvas.fillRectangle(compositionLeft, textTop + font.getLineHeight() - UNDERLINE_HEIGHT,
                                 font.measure(composition.getText()), UNDERLINE_HEIGHT, color);
        }

        if (input.isFocused()) {
            float cursorLeft = x + inset + font.measure(shown.substring(0, shownCursor));

            canvas.fillRectangle(cursorLeft, textTop, CURSOR_WIDTH, font.getLineHeight(), theme.getColor(FOCUS_COLOR));
        }

        canvas.setClip(0, 0, -1, -1);
        FieldSkinUtils.drawOutline(canvas, theme, x, y, width, height, input.isFocused());
    }


    private final @NotNull TextEditModel model;

    /**
     * Creates an empty {@link TextInput} instance.
     *
     * @param maximumLength the most code points the text takes, or {@link TextEditModel#UNLIMITED}
     */
    public TextInput(int maximumLength) {
        super("");

        this.model = new TextEditModel("", maximumLength, "");
    }

    /**
     * @return the cursor position, a UTF-16 index of the text on a code point boundary
     */
    public final int getCursor() {
        return this.model.getCaret();
    }

    /**
     * @return the composition of the input method shown at the cursor, not part of the text, or {@code null} without one
     */
    public final @Nullable TextComposition getComposition() {
        return this.model.getComposition();
    }

    /**
     * Sets the text and moves the cursor after it.
     *
     * @param text the text
     */
    @Override
    public void setText(@NotNull String text) {
        super.setText(text);

        this.model.setText(text);
    }

    /**
     * @return {@code true} always: a text input takes presses
     */
    @Override
    public boolean isPressable() {
        return true;
    }

    /**
     * @return {@code true} always: a text input takes the focus
     */
    @Override
    public boolean isFocusable() {
        return true;
    }

    /**
     * @return {@code true} always: the input method composes text into a focused text input
     */
    @Override
    public boolean isTextInput() {
        return true;
    }


    /**
     * Activates the widget: a text input reports no activation, so Enter reaches the layer's default widget.
     *
     * @return {@code false} always
     */
    @Override
    public boolean activate() {
        return false;
    }

    /**
     * Takes a key while the widget has the focus: the editing and cursor keys.
     *
     * @param key the key
     * @return {@code true} if the widget used the key, {@code false} to let the layer handle it
     */
    @Override
    public boolean handleKey(@NotNull UiKey key) {
        TextEditKey editing = switch (key) {
            case BACKSPACE -> TextEditKey.BACKSPACE;
            case DELETE -> TextEditKey.DELETE;
            case LEFT -> TextEditKey.LEFT;
            case RIGHT -> TextEditKey.RIGHT;
            case HOME -> TextEditKey.HOME;
            case END -> TextEditKey.END;
            default -> null;
        };

        if (editing == null) {
            return false;
        }

        if (this.model.press(editing)) {
            super.setText(this.model.getText());
            this.reportChanged();
        }

        return true;
    }

    /**
     * Takes a typed character while the widget has the focus: a printable character inserts at the cursor while the text has fewer code points
     * than its limit.
     *
     * @param codePoint the character
     * @return {@code true} if the widget used the character, {@code false} to let the layer handle it
     */
    @Override
    public boolean handleCharacter(int codePoint) {
        if (codePoint < FIRST_PRINTABLE || Character.isISOControl(codePoint)) {
            return false;
        }

        if (this.model.type(codePoint)) {
            super.setText(this.model.getText());
            this.reportChanged();
        }

        return true;
    }

    /**
     * Shows the model's text when an edit changed it and reports the change.
     */
    private void showEditedText() {
        String edited = this.model.getText();

        if (!edited.equals(this.getText())) {
            super.setText(edited);
            this.reportChanged();
        }
    }

    /**
     * Takes a changed composition of the input method while the widget has the focus: the widget shows it in place of the previous one.
     * <p>
     * The composition shows at the cursor under the rules of typing ({@link TextEditModel#compose}); a refused one is not shown.
     *
     * @param composition the composition; an empty text ends it
     * @return {@code true} if the widget shows or ended the composition, {@code false} to let the layer handle it (the client cancels a composition nothing shows)
     */
    @Override
    public boolean handleCompositionChanged(@NotNull TextComposition composition) {
        boolean shown = this.model.compose(composition);

        this.showEditedText();

        return shown;
    }

    /**
     * Takes composed text that is final while the widget has the focus: the widget takes it as typed text in place of its composition.
     *
     * @param text the final text, possibly empty
     * @return {@code true} always: the widget took the text, as far as the rules of typing let it
     */
    @Override
    public boolean handleCompositionCommitted(@NotNull String text) {
        this.model.commitComposition(text);
        this.showEditedText();

        return true;
    }

    /**
     * Takes the end of a composition without text while the widget has the focus: the widget forgets the composition it shows.
     *
     * @return {@code true} always: the widget used the cancel
     */
    @Override
    public boolean handleCompositionCanceled() {
        this.model.cancelComposition();

        return true;
    }

    /**
     * Called when the widget loses the focus: the composition it shows is forgotten.
     */
    @Override
    protected void onFocusLost() {
        this.model.cancelComposition();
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
