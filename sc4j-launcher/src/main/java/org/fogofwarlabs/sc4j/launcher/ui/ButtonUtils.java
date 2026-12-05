package org.fogofwarlabs.sc4j.launcher.ui;

import javafx.scene.control.Button;
import org.jetbrains.annotations.NotNull;

/**
 * Creates the buttons of the launcher theme: buttons of a role, small buttons for panel headers and footers, and menu entries.
 */
public final class ButtonUtils {
    private static final @NotNull String PRIMARY_STYLE_CLASS = "primary";
    private static final @NotNull String DANGER_STYLE_CLASS = "danger";
    private static final @NotNull String TEXT_ONLY_STYLE_CLASS = "text-only";
    private static final @NotNull String SMALL_STYLE_CLASS = "small";
    private static final @NotNull String MENU_ITEM_STYLE_CLASS = "menu-item";

    /**
     * Creates a button.
     *
     * @param text the text
     * @param role the role, which selects the look
     * @return the created button
     */
    public static @NotNull Button createButton(@NotNull String text, @NotNull ButtonRole role) {
        Button button = new Button(text);

        switch (role) {
            case PRIMARY -> button.getStyleClass().add(PRIMARY_STYLE_CLASS);
            case DANGER -> button.getStyleClass().add(DANGER_STYLE_CLASS);
            case TEXT_ONLY -> button.getStyleClass().add(TEXT_ONLY_STYLE_CLASS);
            case SECONDARY -> {
                // The default button look is the secondary look.
            }
        }

        return button;
    }

    /**
     * Creates a small button, for panel headers and footers.
     *
     * @param text the text
     * @param role the role, which selects the look
     * @return the created button
     */
    public static @NotNull Button createSmallButton(@NotNull String text, @NotNull ButtonRole role) {
        Button button = createButton(text, role);

        button.getStyleClass().add(SMALL_STYLE_CLASS);

        return button;
    }

    /**
     * Creates a menu entry: a flat button as wide as its menu, its text on the left.
     *
     * @param text the text
     * @return the created button
     */
    public static @NotNull Button createMenuButton(@NotNull String text) {
        Button button = new Button(text);

        button.getStyleClass().add(MENU_ITEM_STYLE_CLASS);
        button.setMaxWidth(Double.MAX_VALUE);

        return button;
    }


    private ButtonUtils() {
    }
}
