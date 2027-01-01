package org.fogofwarlabs.sc4j.engine.client.ui.model;

import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Names the editing keys of a {@link TextEditModel}, beside the typed characters.
 */
public enum TextEditKey {
    /**
     * Removes the selection, or the character before the caret.
     */
    BACKSPACE,
    /**
     * Removes the selection, or the character after the caret.
     */
    DELETE,
    /**
     * Moves the caret one character left, or to the start of the selection.
     */
    LEFT,
    /**
     * Moves the caret one character right, or to the end of the selection.
     */
    RIGHT,
    /**
     * Moves the caret to the beginning.
     */
    HOME,
    /**
     * Moves the caret to the end.
     */
    END;

    /**
     * Returns the editing key of a key.
     *
     * @param key the key
     * @return the editing key, or {@code null} if the key is none
     */
    public static @Nullable TextEditKey ofKey(@NotNull Key key) {
        return switch (key) {
            case BACKSPACE -> BACKSPACE;
            case DELETE -> DELETE;
            case LEFT -> LEFT;
            case RIGHT -> RIGHT;
            case HOME -> HOME;
            case END -> END;
            default -> null;
        };
    }
}
