package org.fogofwarlabs.sc4j.engine.client.console;

import org.fogofwarlabs.sc4j.engine.client.host.TextComposition;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.input.KeyModifier;
import org.fogofwarlabs.sc4j.engine.client.ui.model.TextClipboard;
import org.fogofwarlabs.sc4j.engine.client.ui.model.TextEditKey;
import org.fogofwarlabs.sc4j.engine.client.ui.model.TextEditModel;
import org.fogofwarlabs.sc4j.engine.client.ui.model.TextEditOperation;
import org.jetbrains.annotations.NotNull;

import java.util.function.Consumer;

/**
 * Holds the line a player types, without drawing it: the input model of the {@link Console}. While open it edits the line through a
 * {@link TextEditModel}, with the keys of {@link TextEditKey} and {@link TextEditOperation} and the text and composition of an input method, and
 * passes a submitted non-blank line to its receiver.
 */
public class CommandLine {
    private final @NotNull Consumer<@NotNull String> receiver;
    private final @NotNull TextClipboard clipboard;

    private final @NotNull TextEditModel editor;
    private boolean open;

    /**
     * Creates a closed {@link CommandLine} instance with an empty line.
     *
     * @param receiver      the receiver of a submitted line
     * @param maximumLength the most code points of the line, or {@link TextEditModel#UNLIMITED}
     * @param clipboard     the clipboard the line cuts to, copies to and pastes from
     */
    public CommandLine(@NotNull Consumer<@NotNull String> receiver, int maximumLength, @NotNull TextClipboard clipboard) {
        this.receiver  = receiver;
        this.clipboard = clipboard;

        this.editor = new TextEditModel("", maximumLength, "");
        this.open   = false;
    }

    /**
     * @return the typed line with its caret, its selection and the composition of the input method
     */
    public @NotNull TextEditModel getEditor() {
        return this.editor;
    }

    /**
     * @return {@code true} if the line takes typed input, {@code false} otherwise
     */
    public boolean isOpen() {
        return this.open;
    }


    /**
     * Opens the line empty.
     */
    public void open() {
        this.editor.setText("");
        this.open = true;
    }

    /**
     * Closes the line and drops the typed text.
     */
    public void close() {
        this.editor.setText("");
        this.open = false;
    }

    /**
     * Closes the line and passes the typed text to the receiver unless it is blank.
     */
    public void submit() {
        String line = this.editor.getText();

        this.close();

        if (!line.isBlank()) {
            this.receiver.accept(line);
        }
    }

    /**
     * Handles an input event while the line is open: typed characters and committed composed text replace the selection or are inserted at the
     * caret, and a changed composition is shown there. The editing keys ({@link TextEditKey#ofKey}) edit the line, with Shift extending the
     * selection, and the keys of the edit operations ({@link TextEditOperation#ofKey}) apply the operation. Enter submits ({@link #submit}),
     * Escape closes.
     *
     * @param event the event
     * @return {@code true} if the line is open and used the event, {@code false} otherwise
     */
    public boolean handleInput(@NotNull InputEvent event) {
        if (!this.open) {
            return false;
        }

        switch (event.getType()) {
            case CHARACTER_TYPED -> {
                this.editor.type(event.getCodePoint());

                return true;
            }
            case COMPOSITION_CHANGED -> {
                TextComposition changed = event.findComposition();

                return changed != null && this.editor.compose(changed);
            }
            case COMPOSITION_COMMITTED -> {
                this.editor.commitComposition(event.getText());

                return true;
            }
            case COMPOSITION_CANCELLED -> {
                this.editor.cancelComposition();

                return true;
            }
            default -> {
            }
        }

        if (!event.isKeyDown()) {
            return false;
        }

        Key key = event.getKey();
        TextEditOperation operation = TextEditOperation.ofKey(key, event.getModifiers());
        TextEditKey editing = TextEditKey.ofKey(key);

        if (operation != null) {
            this.editor.apply(operation, this.clipboard);

            return true;
        }

        if (editing != null) {
            this.editor.press(editing, KeyModifier.SHIFT.isIn(event.getModifiers()));

            return true;
        }

        switch (key) {
            case ENTER, KEYPAD_ENTER -> this.submit();
            case ESCAPE -> this.close();
            default -> {
                return false;
            }
        }

        return true;
    }
}
