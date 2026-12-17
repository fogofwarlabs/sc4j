package org.fogofwarlabs.sc4j.engine.computer;

import org.fogofwarlabs.sc4j.engine.game.GameOutcome;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.fogofwarlabs.sc4j.engine.hook.HookPoint;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitLifecycleListener;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Runs the computer players of a game: one {@link ComputerController} per computer slot. A computer player acts through the game's systems,
 * submits no commands, and hears the game through the unit lifecycle ({@link UnitLifecycleListener}), the game outcome
 * ({@link GameOutcome#PLAYER_DECIDED}) and the hook points of other systems ({@link HookPoint}).
 * <p>
 * The system runs the controllers in an order that depends only on the simulation state, draws random values only from the game's random
 * generator and allocates nothing per tick.
 * <p>
 * The interface does not require a tick phase; {@link StandardComputerPlayerSystem} is also a {@link TickPhase}.
 */
public interface ComputerPlayerSystem extends GameSystem {
    /**
     * The key of the computer player system.
     */
    @NotNull SystemKey<ComputerPlayerSystem> KEY = SystemKey.of("computer-players", ComputerPlayerSystem.class);

    /**
     * Finds the controller of a player.
     *
     * @param player the player
     * @return the controller that plays the player, or {@code null} if no computer plays it
     */
    @Nullable ComputerController getController(@NotNull Player player);
}
