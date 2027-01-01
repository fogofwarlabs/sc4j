package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.engine.client.text.StyledText;
import org.jetbrains.annotations.NotNull;

/**
 * Fills the messages role of a HUD: shows the latest message lines and a status line, such as the game time and speed. The engine default is the
 * {@link MessagePanel}.
 */
public interface MessageDisplay extends HudPart {
    /**
     * Shows a message line in one colour. The default shows it as a {@link StyledText} without spans ({@link #addMessage(StyledText)}).
     *
     * @param message the message
     */
    default void addMessage(@NotNull String message) {
        this.addMessage(StyledText.of(message));
    }

    /**
     * Shows a message line whose spans show in colours of their own, for example the name of a chat line's writer. The oldest line is removed when
     * the display is full.
     *
     * @param message the message
     */
    void addMessage(@NotNull StyledText message);

    /**
     * Sets the status line.
     *
     * @param status the status line, empty for none
     */
    void setStatus(@NotNull String status);

    /**
     * Lets time pass for the lines, for example their fading.
     *
     * @param millis the time since the last frame
     */
    void update(long millis);
}
