package org.fogofwarlabs.sc4j.launcher.ui;

import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import org.jetbrains.annotations.NotNull;

/**
 * Shows an inline notice: a coloured bar, a wrapping text and the notice's actions after the text, such as a small button.
 */
public final class Notice extends HBox {
    private static final @NotNull String NOTICE_STYLE_CLASS = "notice";
    private static final @NotNull String NOTICE_PREFIX = "notice-";

    /**
     * Creates a {@link Notice} instance.
     *
     * @param tone     the colour role
     * @param text     the text
     * @param trailing the nodes after the text
     */
    public Notice(@NotNull Tone tone, @NotNull String text, @NotNull Node @NotNull ... trailing) {
        Label label = LabelUtils.createParagraph(text);

        this.getChildren().add(label);
        this.getChildren().addAll(trailing);
        HBox.setHgrow(label, Priority.ALWAYS);

        this.getStyleClass().add(NOTICE_STYLE_CLASS);

        if (tone != Tone.ACCENT && tone != Tone.NEUTRAL) {
            this.getStyleClass().add(NOTICE_PREFIX + tone.getSuffix());
        }
    }
}
