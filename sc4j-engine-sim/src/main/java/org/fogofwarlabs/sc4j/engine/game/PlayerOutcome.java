package org.fogofwarlabs.sc4j.engine.game;

/**
 * Names where a player stands in a game ({@link GameOutcome}): still playing, won, lost or drawn.
 */
public enum PlayerOutcome {
    /**
     * The player still plays; the game has not decided about the player.
     */
    PLAYING,
    /**
     * The player won.
     */
    VICTORY,
    /**
     * The player lost.
     */
    DEFEAT,
    /**
     * The game ended in a draw for the player: it neither won nor lost, for example when every player that was still playing ended the game
     * together.
     */
    DRAW
}
