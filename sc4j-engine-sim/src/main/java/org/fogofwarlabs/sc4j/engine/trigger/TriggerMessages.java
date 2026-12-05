package org.fogofwarlabs.sc4j.engine.trigger;

import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;

/**
 * Displays the messages of triggers: an optional service of a {@link TriggerContext} ({@link TriggerContext#findMessages}), which the message
 * actions use. A message is an event of the simulation, not state; a client shows it as text.
 */
@FunctionalInterface
public interface TriggerMessages {
    /**
     * Displays a message of a trigger to a player.
     *
     * @param player the player the message is for
     * @param text   the text
     */
    void displayMessage(@NotNull Player player, @NotNull String text);
}
