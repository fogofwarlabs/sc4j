package org.fogofwarlabs.sc4j.engine.trigger;

import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;

/**
 * Receives the trigger messages of {@link StandardTriggerSystem} ({@link StandardTriggerSystem#MESSAGE}). A message is an event, not state; a
 * hook must not change the game.
 */
@FunctionalInterface
public interface TriggerMessageHook {
    /**
     * Called when a trigger displays a message to a player.
     *
     * @param player the player the message is for
     * @param text   the text
     */
    void onMessage(@NotNull Player player, @NotNull String text);
}
