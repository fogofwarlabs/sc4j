package org.fogofwarlabs.sc4j.engine.client.hud;

import org.jetbrains.annotations.NotNull;

/**
 * Fills the console and messages role of a HUD: shows the latest message lines over the world and a status line, for example the game time
 * and the speed. The game screen moves its time on at every update; the layout places it in the free part of the world. The engine default is the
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
