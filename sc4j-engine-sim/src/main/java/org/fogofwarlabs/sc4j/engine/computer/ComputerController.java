package org.fogofwarlabs.sc4j.engine.computer;

import org.fogofwarlabs.sc4j.engine.action.PlayerActions;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;

/**
 * Controls the computer player of one player slot. A {@link ComputerPlayerSystem} creates one controller per computer slot and runs
 * {@link #update} in its tick phase.
 * <p>
 * A controller acts directly on the game through the player actions ({@link Game#getPlayerActions()}) with a request that names no command
 * ({@link PlayerActions#getRequest}), under the same rules as a player's commands. An order outside those rules goes through
 * {@link PlayerActions#assignOrder}. A controller submits no commands; every machine runs the same computer players on the same state.
 * <p>
 * {@link #update} depends only on the simulation state and the game's random generator and allocates nothing per tick.
 */
public interface ComputerController {
    /**
     * @return the player this controller plays
     */
    @NotNull Player getPlayer();


    /**
     * Runs the decisions of this computer player in its system's tick phase.
     *
     * @param game the game
     */
    void update(@NotNull Game game);
}
