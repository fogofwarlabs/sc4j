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
 * Runs the computer players of a game: one {@link ComputerController} per computer slot, run in the system's tick phase. The engine fixes the form:
 * the system is a tick phase of the mod's phase list, a computer player is a {@link ComputerController} that acts through the game's systems and
 * submits no commands, and a computer player hears the simulation through the unit lifecycle (a computer player system that implements
 * {@link UnitLifecycleListener} hears every spawn, completion, removal and owner change), the game outcome ({@link GameOutcome#PLAYER_DECIDED}) and
 * the hook points of the other systems ({@link HookPoint}). What a computer player decides, how its decisions are scheduled within the phase and
 * whether it runs scripts are the mod's. A mod without computer players registers no computer player system.
 * <p>
 * Determinism contract: its phase runs at the system's position in the tick phase list, in every tick its schedule names. It runs the
 * controllers in an order that depends only on the game state (the engine default: slot order), draws random values only from the game's
 * generator and allocates nothing per tick.
 * <p>
 * The interface does not force a tick phase: the standard implementation is also a {@link TickPhase} that the mod lists by the system's key
 * (the default), and a game that runs this step inside its own sequence of another system implements the interface alone and calls its own
 * implementation where its sequence needs it.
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
