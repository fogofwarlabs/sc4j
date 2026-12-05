package org.fogofwarlabs.sc4j.engine.game;

import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;

/**
 * Hears that the game decided about a player ({@link GameOutcome#PLAYER_DECIDED}), for example to end the game screen of a client or to stop a
 * computer player.
 */
@FunctionalInterface
public interface PlayerOutcomeHook {
    /**
     * Called when a player's outcome changes from {@link PlayerOutcome#PLAYING}.
     *
     * @param player  the player
     * @param outcome the new outcome, {@link PlayerOutcome#VICTORY}, {@link PlayerOutcome#DEFEAT} or {@link PlayerOutcome#DRAW}
     */
    void onOutcome(@NotNull Player player, @NotNull PlayerOutcome outcome);
}
