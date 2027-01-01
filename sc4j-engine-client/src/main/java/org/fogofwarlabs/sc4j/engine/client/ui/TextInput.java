package org.fogofwarlabs.sc4j.engine.client.ui;

import org.fogofwarlabs.sc4j.base.text.TextBoundaryUtils;
import org.fogofwarlabs.sc4j.engine.client.host.TextComposition;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.input.KeyModifier;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.text.Font;
import org.fogofwarlabs.sc4j.engine.client.ui.model.TextEditKey;
import org.fogofwarlabs.sc4j.engine.client.ui.model.TextEditModel;
import org.fogofwarlabs.sc4j.engine.client.ui.model.TextEditOperation;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.StyleKey;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.WidgetSkin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Edits a one-line text of at most a maximum length in code points through a {@link TextEditModel}: typed characters replace the selection or
 * insert at the cursor, Backspace and Delete remove the selection or around the cursor, Left, Right, Home and End move the cursor, each over a
 * whole code point. An input method composition shows underlined at the cursor until it is committed; losing the focus cancels it. User edits
 * are reported ({@link #reportChanged}).
 * <p>
 * A press puts the cursor under the pointer and a drag selects from there; a double press selects a word. Shift with a press or a cursor key
 * extends the selection, which shows while the input has the focus. The keys of {@link TextEditOperation#ofKey} select all, cut, copy, paste,
 * undo and redo with the clipboard of the layer ({@link UiLayer#getClipboard}). A text wider than the field scrolls so that the cursor shows
 * ({@link #getScroll}), also while a drag past the left or right edge selects the characters hidden there.
 * <p>
 * Its look is the theme's {@link #SKIN}.
 */
public class TextInput extends TextWidget {
    /**
     * The look of text inputs.
     */
    public static final @NotNull StyleKey<WidgetSkin<TextInput>> SKIN = StyleKey.of("text-input-skin", TextInput::drawPlain);
    /**
     * The least distance of a text input's text from its edges; a larger field padding wins.
     */
    public static final @NotNull StyleKey<Float> TEXT_INSET = StyleKey.of("text-input-text-inset", 3f);

    private static final int FIRST_PRINTABLE = 0x20;
    private static final int TRANSPARENT = 0;

    private static final float HALF = 2;

    private static void drawPlain(@NotNull Canvas canvas, @NotNull Theme theme, @NotNull TextInput input, float x, float y) {
        Font font = theme.get(FONT);
        float width = input.getWidth();
        float height = input.getHeight();
        int color = theme.getColor(input.isEnabled() ? TEXT_COLOR : DISABLED_TEXT_COLOR);
        float inset = FieldSkinUtils.getInset(theme, theme.getSize(TEXT_INSET));
        float textTop = y + (height - font.getLineHeight()) / HALF;

        FieldSkinUtils.drawBackground(canvas, theme, x, y, width, height);
        canvas.setClip((int) (x + inset), (int) y, (int) (width - 2 * inset), (int) height);

        int selectionColor = input.isFocused() ? theme.getColor(SELECTION_COLOR) : TRANSPARENT;
        float cursorLeft = FieldSkinUtils.drawEditedText(canvas, font, input.model, input.scroll, x + inset, textTop, color, selectionColor);

        if (input.isFocused()) {
            canvas.fillRectangle(cursorLeft, textTop, FieldSkinUtils.CARET_WIDTH, font.getLineHeight(), theme.getColor(FOCUS_COLOR));
        }

        canvas.setClip(0, 0, -1, -1);
        FieldSkinUtils.drawOutline(canvas, theme, x, y, width, height, input.isFocused());
    }


    private final @NotNull TextEditModel model;

    private int scroll;
    /**
     * Whether the held press selected a word, which its drag keeps.
     */
    private boolean wordPressed;

    /**
     * Creates an empty {@link TextInput} instance.
     *
     * @param maximumLength the most code points of the text, or {@link TextEditModel#UNLIMITED}
     */
    public TextInput(int maximumLength) {
        super("");

        this.model = new TextEditModel("", maximumLength, "");

        this.scroll      = 0;
        this.wordPressed = false;
    }

    /**
     * @return the cursor position, a UTF-16 index of the text on a code point boundary
     */
    public final int getCursor() {
        return this.model.getCaret();
    }

    /**
     * @return the first selected UTF-16 index of the text, equal to {@link #getSelectionEnd} without a selection
     */
    public final int getSelectionStart() {
        return this.model.getSelectionStart();
    }

    /**
     * @return the UTF-16 index of the text after the selection, equal to {@link #getSelectionStart} without a selection
     */
    public final int getSelectionEnd() {
        return this.model.getSelectionEnd();
    }

    /**
     * Returns the first character the field shows, which follows the cursor each time the input is drawn: a UTF-16 index of the text with the
     * composition at the cursor ({@link TextEditModel#getShownText}).
     *
     * @return the index, {@code 0} while the whole text fits the field
     */
    public final int getScroll() {
        return this.scroll;
    }

    /**
     * @return the composition of the input method shown at the cursor, not part of the text, or {@code null} without one
     */
    public final @Nullable TextComposition findComposition() {
        return this.model.findComposition();
    }

    /**
     * Sets the text, moves the cursor after it and drops the selection, the composition and the undo history.
     *
     * @param text the text
     */
    @Override
    public void setText(@NotNull String text) {
        super.setText(text);

        this.model.setText(text);
        this.scroll = 0;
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
     * Activates the widget: a text input reports no activation.
     *
     * @return {@code false} always
     */
    @Override
    public boolean activate() {
        return false;
    }

    /**
     * Finds the index of the text at a position in the widget; a position on the composition is the cursor's. A position past the left or right
     * edge of the field finds the characters that the scroll hides there.
     */
    private int findIndexAt(float x) {
        Theme theme = this.getTheme();
        Font font = theme.get(FONT);
        String shown = this.model.getShownText();
        int first = Math.min(this.scroll, shown.length());
        int cursor = this.getCursor();
        float hiddenWidth = font.measure(shown.substring(0, first));
        float position = hiddenWidth + x - FieldSkinUtils.getInset(theme, theme.getSize(TEXT_INSET));
        int index = TextBoundaryUtils.findIndexAt(shown, position, font::measure);

        return index <= cursor ? index : Math.max(cursor, index - (shown.length() - this.getText().length()));
    }

    private boolean isExtending() {
        UiLayer layer = this.findLayer();

        return layer != null && KeyModifier.SHIFT.isIn(layer.getModifiers());
    }

    /**
     * Called when a left press goes to the widget.
     * <p>
     * Puts the cursor under the pointer, with Shift extending the selection; a double press selects the word there.
     *
     * @param x the x relative to the widget
     * @param y the y relative to the widget
     * @return {@code true} if the press itself activates the widget (the layer reports it), {@code false} otherwise
     */
    @Override
    protected boolean onPressed(float x, float y) {
        UiLayer layer = this.findLayer();
        int index = this.findIndexAt(x);

        this.wordPressed = layer != null && layer.isDoublePress();

        if (this.wordPressed) {
            this.model.selectWord(index);
        } else {
            this.model.moveCaret(index, this.isExtending());
        }

        return false;
    }

    /**
     * Called when the pointer moves while the widget holds the press.
     * <p>
     * Extends the selection to the pointer; a word selected by the press stays selected.
     *
     * @param x the x relative to the widget
     * @param y the y relative to the widget
     */
    @Override
    protected void onDragged(float x, float y) {
        if (!this.wordPressed) {
            this.model.moveCaret(this.findIndexAt(x), true);
        }
    }

    /**
     * Takes the press of a key while the widget has the focus, before the layer takes it as a {@link UiKey} ({@link #handleKey}): the keys of the
     * edit operations ({@link TextEditOperation#ofKey}).
     *
     * @param key       the pressed key
     * @param modifiers the held modifiers, a mask of {@link KeyModifier} bits
     * @return {@code true} if the widget used the press, {@code false} to let the layer handle it
     */
    @Override
    public boolean handleKeyPressed(@NotNull Key key, int modifiers) {
        TextEditOperation operation = TextEditOperation.ofKey(key, modifiers);
        UiLayer layer = this.findLayer();

        if (operation == null || layer == null) {
            return false;
        }

        this.model.apply(operation, layer.getClipboard());
        this.showEditedText();

        return true;
    }

    /**
     * Takes a key while the widget has the focus: the editing and cursor keys; a cursor key with Shift extends the selection.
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

        this.model.press(editing, this.isExtending());
        this.showEditedText();

        return true;
    }

    /**
     * Takes a typed character while the widget has the focus: a printable character replaces the selection or inserts at the cursor while the
     * text has fewer code points than its limit.
     *
     * @param codePoint the character
     * @return {@code true} if the widget used the character, {@code false} to let the layer handle it
     */
    @Override
    public boolean handleCharacter(int codePoint) {
        if (codePoint < FIRST_PRINTABLE || Character.isISOControl(codePoint)) {
            return false;
        }

        this.model.type(codePoint);
        this.showEditedText();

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
     * Takes a changed input method composition while the widget has the focus. The client cancels a composition no widget takes.
     * <p>
     * The composition shows at the cursor under the rules of typing ({@link TextEditModel#compose}); a refused one is not shown.
     *
     * @param composition the composition; an empty text ends it
     * @return {@code true} if the widget shows or ended the composition, {@code false} to let the layer handle it
     */
    @Override
    public boolean handleCompositionChanged(@NotNull TextComposition composition) {
        boolean shown = this.model.compose(composition);

        this.showEditedText();

        return shown;
    }

    /**
     * Takes final composed text while the widget has the focus, as typed text in place of its composition.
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
     * Takes the end of a composition without text while the widget has the focus: the widget drops the composition it shows.
     *
     * @return {@code true} always: the widget used the cancel
     */
    @Override
    public boolean handleCompositionCancelled() {
        this.model.cancelComposition();

        return true;
    }

    /**
     * Called when the widget loses the focus: cancels the composition it shows.
     */
    @Override
    protected void onFocusLost() {
        this.model.cancelComposition();
    }

    /**
     * Moves the scroll so that the cursor shows and the text fills the field as far as it can.
     */
    private void updateScroll(@NotNull Theme theme) {
        Font font = theme.get(FONT);
        float shownWidth = this.getWidth() - 2 * FieldSkinUtils.getInset(theme, theme.getSize(TEXT_INSET)) - FieldSkinUtils.CARET_WIDTH;
        String shown = this.model.getShownText();

        if (font.measure(shown) <= shownWidth) {
            this.scroll = 0;

            return;
        }

        int cursor = this.model.getShownCaret();
        // Moves an index inside a surrogate pair to the end of the pair.
        int previous = shown.offsetByCodePoints(0, shown.codePointCount(0, Math.min(this.scroll, cursor)));
        int first = cursor;

        while (first > previous && font.measure(shown.substring(shown.offsetByCodePoints(first, -1), cursor)) <= shownWidth) {
            first = shown.offsetByCodePoints(first, -1);
        }

        while (first > 0 && font.measure(shown.substring(shown.offsetByCodePoints(first, -1))) <= shownWidth) {
            first = shown.offsetByCodePoints(first, -1);
        }

        this.scroll = first;
    }

    /**
     * Draws the widget itself through the theme's {@link #SKIN}, scrolled to the cursor.
     *
     * @param canvas the canvas that draws
     * @param theme  the theme
     * @param x      the widget's left edge on the canvas
     * @param y      the widget's top edge on the canvas
     */
    @Override
    protected void drawWidget(@NotNull Canvas canvas, @NotNull Theme theme, float x, float y) {
        this.updateScroll(theme);
        theme.get(SKIN).draw(canvas, theme, this, x, y);
    }
}
