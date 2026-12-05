package org.fogofwarlabs.sc4j.demo.client;

import org.fogofwarlabs.sc4j.engine.client.ui.Label;
import org.fogofwarlabs.sc4j.engine.client.ui.LayerController;
import org.fogofwarlabs.sc4j.engine.client.ui.TextInput;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayer;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Shows one dialog of the demo's pack as a popup over the current screen: a modal layer on the client's layer stack, centred over the screen, which
 * the theme dims ({@link DemoSkin#MODAL_BACKDROP_COLOR}) and which keeps updating under it; the popup takes every input while it is open and needs
 * its dialog's size with a margin, so the client draws a smaller window at a lower scale instead of cutting the dialog. Its owner fills its widgets
 * after it opened and binds their handlers in its controller ({@link #getController}); the popup closes itself on {@link #close()}. The
 * {@value #PROMPT} dialog asks one question: a title ({@link #TITLE_ID}), a line of text ({@link #TEXT_ID}), an input ({@link #INPUT_ID}, hidden when
 * the question needs none) and OK ({@link #OK_ID}) and Cancel ({@link #CANCEL_ID}); the {@value #QUESTION} dialog asks one question without input in
 * the same controls, a row lower.
 */
public final class DemoPopup extends UiLayer {
    /**
     * The pack id of the dialog of one question.
     */
    public static final @NotNull String PROMPT = "prompt";
    /**
     * The pack id of the dialog of one question without input.
     */
    public static final @NotNull String QUESTION = "question";
    /**
     * The id of the prompt's title.
     */
    public static final int TITLE_ID = 2;
    /**
     * The id of the prompt's line of text.
     */
    public static final int TEXT_ID = 3;
    /**
     * The id of the prompt's input; the question has none.
     */
    public static final int INPUT_ID = 10;
    /**
     * The id of the OK button of every popup dialog (prompt, question, options), the dialog's default control.
     */
    public static final int OK_ID = 20;
    /**
     * The id of the Cancel button of every popup dialog (prompt, question, options), which Escape activates.
     */
    public static final int CANCEL_ID = 21;

    /**
     * The logical margin the client keeps around the popup's dialog on each side.
     */
    private static final int DIALOG_MARGIN = 16;

    /**
     * Opens a popup over the client's current scene and plays the open sound; the owner binds the handlers of its controls afterwards.
     *
     * @param demo     the demo's shared services
     * @param dialogId the pack id of the popup's dialog
     * @return the open popup
     * @throws IOException if the dialog cannot be read
     */
    public static @NotNull DemoPopup open(@NotNull DemoClient demo, @NotNull String dialogId) throws IOException {
        DemoPopup popup = new DemoPopup(demo, dialogId);

        demo.fillDialog(popup, dialogId);
        demo.getClient().getLayers().push(popup);
        demo.getSounds().play(DemoSounds.OPEN);

        return popup;
    }

    /**
     * Opens the prompt over the client's current scene: one question with its title and line, with an input, or the question dialog
     * without one. The owner binds the handlers of OK and Cancel afterwards.
     *
     * @param demo  the demo's shared services
     * @param title the title
     * @param text  the line of text
     * @param input {@code true} to ask for a text, which the input starts empty and focused for, {@code false} for OK and Cancel alone
     * @return the open prompt
     * @throws IOException if the dialog cannot be read
     */
    public static @NotNull DemoPopup openPrompt(@NotNull DemoClient demo, @NotNull String title, @NotNull String text, boolean input) throws IOException {
        DemoPopup popup = open(demo, input ? PROMPT : QUESTION);
        LayerController controller = popup.getController();

        controller.get(TITLE_ID, Label.class).setText(title);
        controller.get(TEXT_ID, Label.class).setText(text);

        if (input) {
            popup.setFocused(controller.get(INPUT_ID, TextInput.class));
        }

        return popup;
    }


    private final @NotNull DemoClient demo;
    private final @NotNull String dialogId;

    private boolean closed;

    private DemoPopup(@NotNull DemoClient demo, @NotNull String dialogId) {
        super(dialogId, demo.getTheme(), true);

        this.demo     = demo;
        this.dialogId = dialogId;

        this.closed = false;

        this.setPlacement(Placement.CENTERED);
        this.setMargin(DIALOG_MARGIN);
    }

    /**
     * @return the pack id of the popup's dialog
     */
    public @NotNull String getDialogId() {
        return this.dialogId;
    }

    /**
     * @return the popup's layer: the popup itself
     */
    public @NotNull UiLayer requireLayer() {
        return this;
    }

    /**
     * @return {@code true} if the popup is open, {@code false} once it closed
     */
    public boolean isOpen() {
        return !this.closed;
    }


    /**
     * Closes the popup: takes its layer off the client's layer stack the first time; later calls do nothing.
     */
    public void close() {
        if (this.closed) {
            return;
        }

        this.closed = true;
        this.demo.getClient().getLayers().remove(this);
    }
}
