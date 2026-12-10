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
 * Creates the {@link GameSession}s of a created {@link Game}: a local game, a replay or a network game. The factory binds the game, its
 * inputs, its {@link ReplayPlayer} or its network session to a simulation driver, with the game's command types
 * ({@link GameSource#getCommands()}). A local game runs each tick when asked and confirms it at once. A game with its own driver over its own
 * {@link Simulation} gets a session of any kind around that driver.
 */
public final class SessionFactory {
    /**
     * Runs a tick whenever asked and confirms it at once.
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
         * Runs the next tick of the simulation if it may run now.
         * <p>
         * Confirms the tick after it ran.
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
     * Creates a {@link GameSession} instance of a local game whose local player's commands go to a {@link LocalInputs} queue.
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
     * Creates a {@link GameSession} instance of a local game with a mod's own command path: the local player's commands go to the mod's sink,
     * and the mod's inputs hand over every command.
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
     * Creates a {@link GameSession} instance of a local game whose ticks the game's own driver runs. The local player's commands go to the
     * game's sink.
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
     * Creates a {@link GameSession} instance of a replay without local player, run by a {@link ReplayPlayer} or the game's own replay driver.
     *
     * @param driver   the driver of the replay
     * @param commands the command types of the game by id
     * @return the created {@link GameSession} instance
     */
    public static @NotNull GameSession createReplay(@NotNull SimulationDriver driver, @NotNull CommandRegistry<? extends CommandType<?>> commands) {
        return new GameSession(GameSession.Kind.REPLAY, driver, commands, null, null, null);
    }

    /**
     * Creates a {@link GameSession} instance of a network game over this machine's network session. The local player's commands go to the
     * session's outgoing sink.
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
     * {@link NetworkSession}. The local player's commands go to the game's outgoing sink; the session reports the driver's status
     * ({@link GameSession#getNetworkStatus()}).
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
