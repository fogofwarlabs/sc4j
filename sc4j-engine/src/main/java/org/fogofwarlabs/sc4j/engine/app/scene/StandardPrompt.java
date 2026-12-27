package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.engine.app.AppText;
import org.fogofwarlabs.sc4j.engine.app.AppTexts;
import org.fogofwarlabs.sc4j.engine.client.ui.Button;
import org.fogofwarlabs.sc4j.engine.client.ui.LayerController;
import org.fogofwarlabs.sc4j.engine.client.ui.TextInput;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayer;
import org.jetbrains.annotations.NotNull;

import java.util.function.Consumer;

/**
 * Asks the player through popups built in code ({@link MenuLayerBuilder}) over the client's current scene: a text, with OK and Cancel, or a
 * question, with Yes and No. OK and Yes, also through Enter, close the popup and hand over the answer; Cancel, No and Escape close it without one.
 * The owner may close an open popup itself ({@link StandardClient#closePopup}).
 */
public final class StandardPrompt {
    /**
     * Opens a popup that asks for a text: the title, a labelled input, which starts empty and has the focus, and OK and Cancel.
     *
     * @param standard      the shared services of the default scenes
     * @param title         the title
     * @param label         the label of the input
     * @param maximumLength the most code points the text takes
     * @param answered      the handler of the text, called after the popup closed
     * @return the open popup's layer
     */
    public static @NotNull UiLayer openInput(@NotNull StandardClient standard, @NotNull String title, @NotNull String label, int maximumLength,
                                             @NotNull Consumer<@NotNull String> answered) {
        MenuLayerBuilder builder = new MenuLayerBuilder("prompt", standard.getLook().getTheme(), true, title);
        TextInput input = builder.addInput(label, maximumLength);

        return open(standard, builder, AppText.OK, AppText.CANCEL, () -> answered.accept(input.getText()));
    }

    /**
     * Opens a popup that asks a question: the title, the question and Yes and No.
     *
     * @param standard  the shared services of the default scenes
     * @param title     the title
     * @param question  the question
     * @param confirmed the handler of Yes, called after the popup closed
     * @return the open popup's layer
     */
    public static @NotNull UiLayer openQuestion(@NotNull StandardClient standard, @NotNull String title, @NotNull String question,
                                                @NotNull Runnable confirmed) {
        MenuLayerBuilder builder = new MenuLayerBuilder("question", standard.getLook().getTheme(), true, title);

        builder.addText(question);

        return open(standard, builder, AppText.YES, AppText.NO, confirmed);
    }

    private static @NotNull UiLayer open(@NotNull StandardClient standard, @NotNull MenuLayerBuilder builder,
                                         @NotNull AppText accept, @NotNull AppText decline, @NotNull Runnable accepted) {
        AppTexts texts = standard.getTexts();
        Button acceptButton = builder.addButton(texts.get(accept));
        Button declineButton = builder.addButton(texts.get(decline));
        UiLayer popup = builder.build();
        LayerController controller = popup.getController();

        controller.bind(acceptButton).onActivated(button -> {
            standard.closePopup(popup);
            accepted.run();
        });
        controller.bind(declineButton).onActivated(button -> standard.closePopup(popup));

        standard.openPopup(popup);

        return popup;
    }

    private StandardPrompt() {
    }
}
