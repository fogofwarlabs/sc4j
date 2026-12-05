package org.fogofwarlabs.sc4j.launcher.ui;

import javafx.scene.control.TextArea;
import org.jetbrains.annotations.NotNull;

/**
 * Creates the read-only text areas of the launcher theme: monospaced logs and file contents, and wrapped plain text.
 */
public final class TextAreaUtils {
    /**
     * Creates a read-only monospaced text area, for logs and file contents.
     *
     * @param text       the text
     * @param styleClass {@code log-area} or {@code code-area}
     * @return the created text area
     */
    public static @NotNull TextArea createCodeArea(@NotNull String text, @NotNull String styleClass) {
        TextArea area = new TextArea(text);

        area.getStyleClass().add(styleClass);
        area.setEditable(false);

        return area;
    }

    /**
     * Creates a read-only text area of wrapped plain text in the body font that scrolls, for longer text such as release notes; a dialog
     * gives it its height ({@link ModalDialog#addGrowingContent}).
     *
     * @param text the text
     * @return the created text area
     */
    public static @NotNull TextArea createTextArea(@NotNull String text) {
        TextArea area = new TextArea(text);

        area.setEditable(false);
        area.setWrapText(true);

        return area;
    }


    private TextAreaUtils() {
    }
}
