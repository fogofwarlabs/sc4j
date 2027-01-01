package org.fogofwarlabs.sc4j.engine.client.ui.model;

import org.fogofwarlabs.sc4j.base.text.TextBoundaryUtils;
import org.fogofwarlabs.sc4j.engine.client.host.TextComposition;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.Predicate;

/**
 * Edits one line of text: typing, the editing keys ({@link TextEditKey}), a selection, the clipboard operations and a bounded undo and redo
 * history ({@link TextEditOperation}), a length limit, refused characters and an acceptance test.
 * <p>
 * The caret and the selection ends are UTF-16 indexes of {@link #getText()} that never split a surrogate pair. The editing keys step over whole
 * code points and the length limit counts code points. Consecutive typed characters form one undo step.
 * <p>
 * An input method composition ({@link #compose}) shows at the caret in place of the selection and joins the text only when committed
 * ({@link #commitComposition}). It follows the rules of typing, and any other edit or caret move drops it.
 */
public final class TextEditModel {
    /**
     * The length limit of a text without a limit.
     */
    public static final int UNLIMITED = Integer.MAX_VALUE;
    /**
     * The most undo steps kept.
     */
    public static final int MAXIMUM_UNDO_STEPS = 64;

    private static final int FIRST_PRINTABLE = 0x20;
    /**
     * The selection anchor without a selection.
     */
    private static final int NO_SELECTION = -1;

    /**
     * A state of the text that undo and redo return to.
     */
    private static final class Snapshot {
        private final @NotNull String text;
        private final int caret;

        private Snapshot(@NotNull String text, int caret) {
            this.text  = text;
            this.caret = caret;
        }
    }

    private final int maximumLength;
    private final @NotNull String rejected;
    /**
     * The owner's test of the text a change would leave, or {@code null}.
     */
    private @Nullable Predicate<@NotNull String> acceptance;

    private final @NotNull StringBuilder text;
    private int caret;
    /**
     * The other end of the selection, or {@link #NO_SELECTION}.
     */
    private int anchor;

    private final @NotNull Deque<@NotNull Snapshot> undoSteps;
    private final @NotNull Deque<@NotNull Snapshot> redoSteps;
    /**
     * Whether the last change typed a character, whose undo step the next typed character joins.
     */
    private boolean typing;

    private @Nullable TextComposition composition;

    /**
     * Creates a {@link TextEditModel} instance with the caret at the end of the text.
     *
     * @param text          the initial text
     * @param maximumLength the most code points the text takes, or {@link #UNLIMITED}
     * @param rejected      the characters typing and pasting refuse
     */
    public TextEditModel(@NotNull String text, int maximumLength, @NotNull String rejected) {
        this.maximumLength = maximumLength;
        this.rejected      = rejected;
        this.acceptance    = null;

        this.text   = new StringBuilder(text);
        this.caret  = this.text.length();
        this.anchor = NO_SELECTION;

        this.undoSteps = new ArrayDeque<>();
        this.redoSteps = new ArrayDeque<>();
        this.typing    = false;

        this.composition = null;
    }

    /**
     * @return the text
     */
    public @NotNull String getText() {
        return this.text.toString();
    }

    /**
     * Sets the text, moves the caret after it and forgets the selection, the composition and the undo history.
     *
     * @param text the text
     */
    public void setText(@NotNull String text) {
        this.text.setLength(0);
        this.text.append(text);

        this.caret       = this.text.length();
        this.anchor      = NO_SELECTION;
        this.composition = null;

        this.undoSteps.clear();
        this.redoSteps.clear();
        this.typing = false;
    }

    /**
     * @return the most code points the text takes, or {@link #UNLIMITED}
     */
    public int getMaximumLength() {
        return this.maximumLength;
    }

    /**
     * @return the caret position, a UTF-16 index of the text on a code point boundary
     */
    public int getCaret() {
        return this.caret;
    }

    /**
     * @return the first selected UTF-16 index, equal to {@link #getSelectionEnd} without a selection
     */
    public int getSelectionStart() {
        return this.anchor == NO_SELECTION ? this.caret : Math.min(this.anchor, this.caret);
    }

    /**
     * @return the UTF-16 index after the selection, equal to {@link #getSelectionStart} without a selection
     */
    public int getSelectionEnd() {
        return this.anchor == NO_SELECTION ? this.caret : Math.max(this.anchor, this.caret);
    }

    /**
     * @return the input method composition shown at the caret, not part of the text, or {@code null} if none
     */
    public @Nullable TextComposition findComposition() {
        return this.composition;
    }

    /**
     * @return the text as it is drawn: with the composition of the input method at the caret
     */
    public @NotNull String getShownText() {
        TextComposition shown = this.composition;

        return shown == null ? this.getText() : new StringBuilder(this.text).insert(this.caret, shown.getText()).toString();
    }

    /**
     * @return the caret position in the drawn text ({@link #getShownText}): within the composition while one is shown, a UTF-16 index
     */
    public int getShownCaret() {
        TextComposition shown = this.composition;

        return shown == null ? this.caret : this.caret + shown.getCursor();
    }

    /**
     * Sets the test of the whole text a change would leave. A refused change does not happen: typing refuses the character, pasting stops at
     * it.
     *
     * @param acceptance the test, or {@code null} for none
     */
    public void setAcceptance(@Nullable Predicate<String> acceptance) {
        this.acceptance = acceptance;
    }


    /**
     * Types a character in place of the selection or at the caret. A control character, a refused character, a character beyond the length
     * limit or a change the acceptance test refuses leaves the text unchanged.
     *
     * @param codePoint the character
     * @return {@code true} if the text changed, {@code false} otherwise
     */
    public boolean type(int codePoint) {
        this.composition = null;

        int start = this.getSelectionStart();
        int end = this.getSelectionEnd();
        int selectedLength = this.text.codePointCount(start, end);

        if (codePoint < FIRST_PRINTABLE || this.rejected.indexOf(codePoint) >= 0 ||
            this.text.codePointCount(0, this.text.length()) - selectedLength >= this.maximumLength) {
            return false;
        }

        String inserted = Character.toString(codePoint);

        if (this.acceptance != null && !this.acceptance.test(new StringBuilder(this.text).replace(start, end, inserted).toString())) {
            return false;
        }

        if (!this.typing) {
            this.rememberStep();
        }

        this.removeSelection();
        this.text.insert(this.caret, inserted);
        this.caret += inserted.length();

        this.typing = true;

        return true;
    }

    /**
     * Applies an editing key without extending the selection ({@link #press(TextEditKey, boolean)}).
     *
     * @param key the key
     * @return {@code true} if the text changed, {@code false} otherwise
     */
    public boolean press(@NotNull TextEditKey key) {
        return this.press(key, false);
    }

    /**
     * Applies an editing key. Backspace and Delete remove a selection; Left and Right collapse it to its start or end. While extending, Left,
     * Right, Home and End move the caret and keep the other end of the selection; Backspace and Delete ignore {@code extend}.
     *
     * @param key    the key
     * @param extend {@code true} if the caret keys extend the selection
     * @return {@code true} if the text changed, {@code false} otherwise
     */
    public boolean press(@NotNull TextEditKey key, boolean extend) {
        this.composition = null;

        int start = this.getSelectionStart();
        int end = this.getSelectionEnd();

        if (extend && key != TextEditKey.BACKSPACE && key != TextEditKey.DELETE) {
            int origin = this.anchor == NO_SELECTION ? this.caret : this.anchor;

            this.caret = switch (key) {
                case LEFT -> this.caret == 0 ? 0 : this.text.offsetByCodePoints(this.caret, -1);
                case RIGHT -> this.caret >= this.text.length() ? this.caret : this.text.offsetByCodePoints(this.caret, 1);
                case HOME -> 0;
                case END -> this.text.length();
                case BACKSPACE, DELETE -> this.caret;
            };

            this.anchor = origin == this.caret ? NO_SELECTION : origin;
            this.typing = false;

            return false;
        }

        if ((key == TextEditKey.BACKSPACE || key == TextEditKey.DELETE) && start < end) {
            this.rememberStep();
            this.removeSelection();

            return true;
        }

        this.anchor = NO_SELECTION;

        switch (key) {
            case BACKSPACE -> {
                if (this.caret == 0) {
                    return false;
                }

                int previous = this.text.offsetByCodePoints(this.caret, -1);

                this.rememberStep();
                this.text.delete(previous, this.caret);
                this.caret = previous;

                return true;
            }
            case DELETE -> {
                if (this.caret >= this.text.length()) {
                    return false;
                }

                this.rememberStep();
                this.text.delete(this.caret, this.text.offsetByCodePoints(this.caret, 1));

                return true;
            }
            case LEFT -> this.caret = start < end || this.caret == 0 ? start : this.text.offsetByCodePoints(this.caret, -1);
            case RIGHT -> this.caret = start < end || this.caret >= this.text.length() ? end : this.text.offsetByCodePoints(this.caret, 1);
            case HOME -> this.caret = 0;
            case END -> this.caret = this.text.length();
        }

        this.typing = false;

        return false;
    }

    /**
     * Moves the caret to an index; an index inside a surrogate pair moves before the pair. Extending keeps the other end of the selection, or
     * the previous caret without a selection; otherwise the selection ends.
     *
     * @param index  the UTF-16 index, clamped to the text
     * @param extend {@code true} if the move extends the selection
     */
    public void moveCaret(int index, boolean extend) {
        this.composition = null;

        int origin = this.anchor == NO_SELECTION ? this.caret : this.anchor;
        int target = Math.clamp(index, 0, this.text.length());

        if (target > 0 && target < this.text.length() && Character.isLowSurrogate(this.text.charAt(target)) &&
            Character.isHighSurrogate(this.text.charAt(target - 1))) {
            target--;
        }

        this.caret  = target;
        this.anchor = extend && origin != target ? origin : NO_SELECTION;
        this.typing = false;
    }

    /**
     * Selects the word around an index ({@link TextBoundaryUtils#findWordStart}) and moves the caret to the word's end.
     *
     * @param index the UTF-16 index, clamped to the text
     */
    public void selectWord(int index) {
        this.composition = null;

        String current = this.text.toString();
        int target = Math.clamp(index, 0, current.length());
        int start = TextBoundaryUtils.findWordStart(current, target);

        this.caret  = TextBoundaryUtils.findWordEnd(current, target);
        this.anchor = start == this.caret ? NO_SELECTION : start;
        this.typing = false;
    }

    /**
     * Applies an edit operation.
     * <ul>
     * <li>{@link TextEditOperation#SELECT_ALL}: the whole text is selected, the caret at its end.</li>
     * <li>{@link TextEditOperation#COPY} and {@link TextEditOperation#CUT}: the selection goes to the clipboard; a cut removes it.</li>
     * <li>{@link TextEditOperation#PASTE}: the clipboard text replaces the selection character by character under the rules of typing;
     * control and refused characters are skipped, and the paste stops at the length limit or where the acceptance test refuses.</li>
     * <li>{@link TextEditOperation#UNDO} and {@link TextEditOperation#REDO}: the text and the caret go back to the state before the last change,
     * or forward again; consecutive typed characters are one step.</li>
     * </ul>
     *
     * @param operation the operation
     * @param clipboard the clipboard
     * @return {@code true} if the text changed, {@code false} otherwise
     */
    public boolean apply(@NotNull TextEditOperation operation, @NotNull TextClipboard clipboard) {
        this.composition = null;

        int start = this.getSelectionStart();
        int end = this.getSelectionEnd();

        switch (operation) {
            case SELECT_ALL -> {
                this.anchor = 0;
                this.caret  = this.text.length();
                this.typing = false;

                return false;
            }
            case COPY, CUT -> {
                if (start == end) {
                    return false;
                }

                clipboard.write(this.text.substring(start, end));

                if (operation == TextEditOperation.COPY) {
                    return false;
                }

                this.rememberStep();
                this.removeSelection();

                return true;
            }
            case PASTE -> {
                String pasted = clipboard.read();

                return pasted != null && this.paste(pasted);
            }
            case UNDO -> {
                return this.restoreStep(this.undoSteps, this.redoSteps);
            }
            case REDO -> {
                return this.restoreStep(this.redoSteps, this.undoSteps);
            }
        }

        return false;
    }

    /**
     * Shows an input method composition at the caret in place of the previous one; an empty text ends it. A composition with a control or
     * refused character, beyond the length limit or refused by the acceptance test in place of the selection is not shown, and the previous one
     * is dropped. The first composition over a selection removes the selection as one undo step.
     *
     * @param composition the composition
     * @return {@code true} if the composition is shown or ended, {@code false} if it is refused
     */
    public boolean compose(@NotNull TextComposition composition) {
        String shown = composition.getText();

        if (shown.isEmpty()) {
            this.composition = null;

            return true;
        }

        int start = this.getSelectionStart();
        int end = this.getSelectionEnd();

        if (!this.accepts(shown, start, end)) {
            this.composition = null;

            return false;
        }

        if (start < end) {
            this.rememberStep();
            this.removeSelection();
        }

        this.composition = composition;
        this.typing      = false;

        return true;
    }

    /**
     * Ends the composition with its final text, which replaces the selection as a paste does ({@link TextEditOperation#PASTE}), as one undo
     * step.
     *
     * @param text the final text, possibly empty
     * @return {@code true} if the text changed, {@code false} otherwise
     */
    public boolean commitComposition(@NotNull String text) {
        this.composition = null;

        return this.paste(text);
    }

    /**
     * Drops the composition without text.
     *
     * @return {@code true} if a composition was shown, {@code false} otherwise
     */
    public boolean cancelComposition() {
        boolean shown = this.composition != null;

        this.composition = null;

        return shown;
    }

    /**
     * Checks whether an insertion in place of a range follows the rules of typing: no control or refused character, the length limit and the
     * acceptance test.
     *
     * @param inserted the inserted text
     * @param start    the range start
     * @param end      the range end
     * @return {@code true} if the insertion is accepted, {@code false} otherwise
     */
    private boolean accepts(@NotNull String inserted, int start, int end) {
        int insertedLength = inserted.codePointCount(0, inserted.length());
        int keptLength = this.text.codePointCount(0, this.text.length()) - this.text.codePointCount(start, end);

        for (int index = 0; index < inserted.length(); index = inserted.offsetByCodePoints(index, 1)) {
            int codePoint = inserted.codePointAt(index);

            if (codePoint < FIRST_PRINTABLE || this.rejected.indexOf(codePoint) >= 0) {
                return false;
            }
        }

        if (keptLength + insertedLength > this.maximumLength) {
            return false;
        }

        return this.acceptance == null || this.acceptance.test(new StringBuilder(this.text).replace(start, end, inserted).toString());
    }

    private boolean paste(@NotNull String pasted) {
        Snapshot before = new Snapshot(this.text.toString(), this.caret);
        boolean changed = this.getSelectionStart() < this.getSelectionEnd();

        this.removeSelection();

        int length = this.text.codePointCount(0, this.text.length());

        for (int codePoint : pasted.codePoints().toArray()) {
            if (codePoint < FIRST_PRINTABLE || this.rejected.indexOf(codePoint) >= 0) {
                continue;
            }

            String inserted = Character.toString(codePoint);

            if (length + 1 > this.maximumLength ||
                this.acceptance != null && !this.acceptance.test(new StringBuilder(this.text).insert(this.caret, inserted).toString())) {
                break;
            }

            this.text.insert(this.caret, inserted);

            this.caret += inserted.length();
            length++;
            changed = true;
        }

        if (changed) {
            this.pushStep(this.undoSteps, before);
        }

        this.typing = false;

        return changed;
    }

    private void removeSelection() {
        int start = this.getSelectionStart();
        int end = this.getSelectionEnd();

        this.anchor = NO_SELECTION;

        if (start == end) {
            return;
        }

        this.text.delete(start, end);

        this.caret = start;
    }

    /**
     * Keeps the state before a change as an undo step and drops the redo steps.
     */
    private void rememberStep() {
        this.pushStep(this.undoSteps, new Snapshot(this.text.toString(), this.caret));

        this.typing = false;
    }

    private void pushStep(@NotNull Deque<Snapshot> steps, @NotNull Snapshot step) {
        if (steps == this.undoSteps) {
            this.redoSteps.clear();
        }

        steps.push(step);

        if (steps.size() > MAXIMUM_UNDO_STEPS) {
            steps.removeLast();
        }
    }

    private boolean restoreStep(@NotNull Deque<Snapshot> from, @NotNull Deque<Snapshot> to) {
        Snapshot step = from.poll();

        if (step == null) {
            return false;
        }

        to.push(new Snapshot(this.text.toString(), this.caret));

        this.text.setLength(0);
        this.text.append(step.text);

        this.caret  = Math.min(step.caret, this.text.length());
        this.anchor = NO_SELECTION;
        this.typing = false;

        return true;
    }
}
