package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameSource;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.simulation.LocalInputs;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.SimulationDriver;
import org.fogofwarlabs.sc4j.engine.simulation.TickInputs;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Creates the {@link GameSession}s of a created engine {@link Game}: a local game, a replay or a network game. The mod creates the game and
 * its inputs (its own input stream), its {@link ReplayPlayer} or its network session; the factory binds them to a simulation and its driver,
 * with the command types of the game ({@link GameSource#getCommands()}), which the session keeps for its client.
 * A local game runs each tick when asked and confirms it at once; a replay runs as its player says; a network game runs as its session lets
 * it. A game with its own driver (its own rules of when ticks run, over its own {@link Simulation}) gets a session of any kind around that
 * driver.
 */
public final class SessionFactory {
    /**
     * Runs a tick whenever asked and confirms it at once: the driver of a game whose ticks never run again.
     */
    private static final class ConfirmingDriver implements SimulationDriver {
        private final @NotNull Simulation simulation;

        private ConfirmingDriver(@NotNull Simulation simulation) {
            this.simulation = simulation;
        }

        /**
         * @return the simulation the driver runs
         */
        @Override
        public @NotNull Simulation getSimulation() {
            return this.simulation;
        }


        /**
         * Runs the next tick of the simulation and confirms it.
         *
         * @return {@code true}: the tick ran
         */
        @Override
        public boolean runTick() {
            this.simulation.tick();
            this.simulation.confirm(this.simulation.getTick());

            return true;
        }
    }

    /**
     * Creates a {@link GameSession} instance of a local game: the local player's commands go to a {@link LocalInputs} queue, which hands them
     * over at each tick.
     *
     * @param game        the game
     * @param commands    the command types of the game by id
     * @param localPlayer the player of the person at this machine
     * @return the created {@link GameSession} instance
     */
    public static @NotNull GameSession createLocal(@NotNull Game game, @NotNull CommandRegistry<? extends CommandType<?>> commands,
                                                   @NotNull Player localPlayer) {
        LocalInputs queue = new LocalInputs();

        return createLocal(game, commands, localPlayer, queue, queue);
    }

    /**
     * Creates a {@link GameSession} instance of a local game with a mod's own command path: the local player's commands go to the mod's sink
     * (for example its own turn buffer), and the mod's inputs hand over every command, the local player's included.
     *
     * @param game        the game
     * @param commands    the command types of the game by id
     * @param localPlayer the player of the person at this machine
     * @param local       the sink of the local player's commands
     * @param inputs      the inputs of every tick
     * @return the created {@link GameSession} instance
     */
    public static @NotNull GameSession createLocal(@NotNull Game game, @NotNull CommandRegistry<? extends CommandType<?>> commands,
                                                   @NotNull Player localPlayer, @NotNull CommandSink local, @NotNull TickInputs inputs) {
        return new GameSession(GameSession.Kind.LOCAL, new ConfirmingDriver(new Simulation(game, inputs)), commands, localPlayer, local, null);
    }

    /**
     * Creates a {@link GameSession} instance of a local game whose ticks the game's own driver runs: the local player's commands go to the
     * game's sink, and the driver's simulation hands over every command through its inputs, the local player's included.
     *
     * @param driver      the driver of the game's simulation
     * @param commands    the command types of the game by id
     * @param localPlayer the player of the person at this machine
     * @param local       the sink of the local player's commands
     * @return the created {@link GameSession} instance
     */
    public static @NotNull GameSession createLocal(@NotNull SimulationDriver driver, @NotNull CommandRegistry<? extends CommandType<?>> commands,
                                                   @NotNull Player localPlayer, @NotNull CommandSink local) {
        return new GameSession(GameSession.Kind.LOCAL, driver, commands, localPlayer, local, null);
    }

    /**
     * Creates a {@link GameSession} instance of a replay without local player whose ticks a replay driver runs: the engine
     * {@link ReplayPlayer} (forward, paused or after a seek) or the game's own replay driver.
     *
     * @param driver   the driver of the replay
     * @param commands the command types of the game by id
     * @return the created {@link GameSession} instance
     */
    public static @NotNull GameSession createReplay(@NotNull SimulationDriver driver, @NotNull CommandRegistry<? extends CommandType<?>> commands) {
        return new GameSession(GameSession.Kind.REPLAY, driver, commands, null, null, null);
    }

    /**
     * Creates a {@link GameSession} instance of a network game over this machine's network session, which is bound to the game: the local
     * player's commands go to the session's outgoing sink, and every player's commands, the local player's included, come back through the
     * session's inputs. The computer players every machine runs act in their system's phase.
     *
     * @param session     the network session of this machine
     * @param commands    the command types of the game by id
     * @param localPlayer the player of the person at this machine, or {@code null} for an observer
     * @return the created {@link GameSession} instance
     */
    public static @NotNull GameSession createNetwork(@NotNull NetworkSession session, @NotNull CommandRegistry<? extends CommandType<?>> commands,
                                                     @Nullable Player localPlayer) {
        return new GameSession(GameSession.Kind.NETWORK, session, commands, localPlayer, session.getOutgoingSink(), session);
    }

    /**
     * Creates a {@link GameSession} instance of a network game whose ticks the game's own network driver runs, without an engine
     * {@link NetworkSession}: the local player's commands go to the game's outgoing sink, and every player's commands come back through the
     * driver's inputs. The driver's status tells a client how the game's network stands ({@link GameSession#getNetworkStatus()}), for example
     * for the engine's waiting dialog.
     *
     * @param driver      the game's network driver
     * @param commands    the command types of the game by id
     * @param localPlayer the player of the person at this machine, or {@code null} for an observer
     * @param outgoing    the sink of the local player's commands
     * @param status      the status of the driver's network session, or {@code null} for a driver that tells none
     * @return the created {@link GameSession} instance
     */
    public static @NotNull GameSession createNetwork(@NotNull SimulationDriver driver, @NotNull CommandRegistry<? extends CommandType<?>> commands,
                                                     @Nullable Player localPlayer, @NotNull CommandSink outgoing, @Nullable SessionStatus status) {
        return new GameSession(GameSession.Kind.NETWORK, driver, commands, localPlayer, outgoing, status);
    }


    private SessionFactory() {
    }
}
