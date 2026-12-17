package org.fogofwarlabs.sc4j.engine.client.hud;

import org.jetbrains.annotations.NotNull;

/**
 * Fills the messages role of a HUD: shows the latest message lines and a status line, such as the game time and speed. The engine default is the
 * {@link MessagePanel}.
 */
public interface MessageDisplay extends HudPart {
    /**
     * Shows a message line, the oldest line making room.
     *
     * @param message the message
     */
    void addMessage(@NotNull String message);

    /**
     * Sets the status line.
     *
     * @param status the status line, empty for none
     */
    void setStatus(@NotNull String status);

    /**
     * Lets time pass for the lines, for example their fading.
     *
     * @param milliseconds the time since the last frame
     */
    void update(long milliseconds);
}
