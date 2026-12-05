package org.fogofwarlabs.sc4j.engine.client.ui;

import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Names the keys that layers and their widgets act on; typed characters reach them separately as code points.
 */
public enum UiKey {
    /**
     * Activates the focused widget or the layer's default widget.
     */
    ENTER,
    /**
     * Activates the layer's cancel widget.
     */
    ESCAPE,
    /**
     * Moves the focus to the next focusable widget.
     */
    TAB,
    /**
     * Deletes the character before the cursor of a text input.
     */
    BACKSPACE,
    /**
     * Deletes the character after the cursor of a text input.
     */
    DELETE,
    /**
     * Moves a cursor or a value left.
     */
    LEFT,
    /**
     * Moves a cursor or a value right.
     */
    RIGHT,
    /**
     * Moves a selection up.
     */
    UP,
    /**
     * Moves a selection down.
     */
    DOWN,
    /**
     * Moves a cursor or a selection to the start.
     */
    HOME,
    /**
     * Moves a cursor or a selection to the end.
     */
    END,
    /**
     * Moves a selection up by a page.
     */
    PAGE_UP,
    /**
     * Moves a selection down by a page.
     */
    PAGE_DOWN;

    /**
     * Finds the layer key of an input key: both Enter keys are {@link #ENTER}.
     *
     * @param key the input key
     * @return the layer key, or {@code null} if layers do not act on the key
     */
    public static @Nullable UiKey find(@NotNull Key key) {
        return switch (key) {
            case ENTER, KEYPAD_ENTER -> ENTER;
            case ESCAPE -> ESCAPE;
            case TAB -> TAB;
            case BACKSPACE -> BACKSPACE;
            case DELETE -> DELETE;
            case LEFT -> LEFT;
            case RIGHT -> RIGHT;
            case UP -> UP;
            case DOWN -> DOWN;
            case HOME -> HOME;
            case END -> END;
            case PAGE_UP -> PAGE_UP;
            case PAGE_DOWN -> PAGE_DOWN;
            default -> null;
        };
    }
}
