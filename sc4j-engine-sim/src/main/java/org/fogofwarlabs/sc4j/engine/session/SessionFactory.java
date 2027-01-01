package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.work.WorkScope;
import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameSource;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.simulation.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Creates the {@link GameSession}s of a created {@link Game}: a local game, a replay or a network game. The factory binds the game, its
 * inputs, its {@link ReplayPlayer} or its network session to a simulation driver, with the game's command types
 * ({@link GameSource#getCommands()}). A local game runs each tick when asked and confirms it at once. A game with its own driver over its own
 * {@link Simulation} gets a session of any kind around that driver.
 * <p>
 * Each session gets its own work scope, a child of the given parent scope: the client's scope, or the run's scope without a client.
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
         * @return the current simulation of the game
         */
        @Override
        public @NotNull Simulation getSimulation() {
            return this.simulation;
        }


        /**
         * Saves the current state of the game and of everything the driver keeps beside it, between two ticks. The game goes back to it with
         * {@link SimulationState#restore()}.
         *
         * @return the created {@link SimulationState} instance
         * @throws IllegalStateException if the game cannot snapshot, a tick failed, or the recorder saves no state
         */
        @Override
        public @NotNull SimulationState saveState() {
            return this.simulation.saveState();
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
     * Creates a {@link GameSession} instance of a local game without local player, such as a game of computer players that a person watches:
     * only the computer players and the game's own rules act.
     *
     * @param parent   the parent of the session's work scope
     * @param game     the game
     * @param commands the command types of the game by id
     * @return the created {@link GameSession} instance
     * @throws IllegalStateException if the parent scope is closed
     */
    public static @NotNull GameSession createLocal(@NotNull WorkScope parent, @NotNull Game game,
                                                   @NotNull CommandRegistry<? extends CommandType<?>> commands) {
        SimulationDriver driver = new ConfirmingDriver(new Simulation(game, new LocalInputs()));

        return new GameSession(GameSession.Kind.LOCAL, openWork(parent), driver, commands, null, null, null, null, null);
    }

    /**
     * Creates a {@link GameSession} instance of a local game whose local player's commands go to a {@link LocalInputs} queue.
     *
     * @param parent      the parent of the session's work scope
     * @param game        the game
     * @param commands    the command types of the game by id
     * @param localPlayer the player of the person at this machine
     * @return the created {@link GameSession} instance
     * @throws IllegalStateException if the parent scope is closed
     */
    public static @NotNull GameSession createLocal(@NotNull WorkScope parent, @NotNull Game game,
                                                   @NotNull CommandRegistry<? extends CommandType<?>> commands, @NotNull Player localPlayer) {
        LocalInputs queue = new LocalInputs();

        return createLocal(parent, game, commands, localPlayer, queue, queue);
    }

    /**
     * Creates a {@link GameSession} instance of a local game with a mod's own command path: the local player's commands go to the mod's sink,
     * and the mod's inputs submit every command.
     *
     * @param parent      the parent of the session's work scope
     * @param game        the game
     * @param commands    the command types of the game by id
     * @param localPlayer the player of the person at this machine
     * @param local       the sink of the local player's commands
     * @param inputs      the inputs of every tick
     * @return the created {@link GameSession} instance
     * @throws IllegalStateException if the parent scope is closed
     */
    public static @NotNull GameSession createLocal(@NotNull WorkScope parent, @NotNull Game game,
                                                   @NotNull CommandRegistry<? extends CommandType<?>> commands, @NotNull Player localPlayer,
                                                   @NotNull CommandSink local, @NotNull TickInputs inputs) {
        SimulationDriver driver = new ConfirmingDriver(new Simulation(game, inputs));

        return new GameSession(GameSession.Kind.LOCAL, openWork(parent), driver, commands, localPlayer, local, null, null, null);
    }

    /**
     * Creates a {@link GameSession} instance of a local game whose ticks the game's own driver runs. The local player's commands go to the
     * game's sink.
     *
     * @param parent      the parent of the session's work scope
     * @param driver      the driver of the game's simulation
     * @param commands    the command types of the game by id
     * @param localPlayer the player of the person at this machine
     * @param local       the sink of the local player's commands
     * @return the created {@link GameSession} instance
     * @throws IllegalStateException if the parent scope is closed
     */
    public static @NotNull GameSession createLocal(@NotNull WorkScope parent, @NotNull SimulationDriver driver,
                                                   @NotNull CommandRegistry<? extends CommandType<?>> commands, @NotNull Player localPlayer,
                                                   @NotNull CommandSink local) {
        return new GameSession(GameSession.Kind.LOCAL, openWork(parent), driver, commands, localPlayer, local, null, null, null);
    }

    /**
     * Creates a {@link GameSession} instance of a replay without local player, run by a {@link ReplayPlayer} or the game's own replay driver. A
     * driver that is a {@link ReplayPlayer} is the player of the session ({@link GameSession#findReplayPlayer()}).
     * <p>
     * A session without a player does not end with the end of the replay ({@link SimulationEnd#FINISHED_REASON}); the game reports that end itself.
     *
     * @param parent   the parent of the session's work scope
     * @param driver   the driver of the replay
     * @param commands the command types of the game by id
     * @return the created {@link GameSession} instance
     * @throws IllegalStateException if the parent scope is closed
     */
    public static @NotNull GameSession createReplay(@NotNull WorkScope parent, @NotNull SimulationDriver driver,
                                                    @NotNull CommandRegistry<? extends CommandType<?>> commands) {
        ReplayPlayer player = driver instanceof ReplayPlayer replayPlayer ? replayPlayer : null;

        return new GameSession(GameSession.Kind.REPLAY, openWork(parent), driver, commands, null, null, player, null, null);
    }

    /**
     * Creates a {@link GameSession} instance of a replay without local player whose {@link ReplayPlayer} is run by the game's own driver.
     *
     * @param parent   the parent of the session's work scope
     * @param driver   the driver of the replay, whose simulation is that of the player
     * @param player   the player of the replay
     * @param commands the command types of the game by id
     * @return the created {@link GameSession} instance
     * @throws IllegalStateException if the parent scope is closed
     */
    public static @NotNull GameSession createReplay(@NotNull WorkScope parent, @NotNull SimulationDriver driver, @NotNull ReplayPlayer player,
                                                    @NotNull CommandRegistry<? extends CommandType<?>> commands) {
        return new GameSession(GameSession.Kind.REPLAY, openWork(parent), driver, commands, null, null, player, null, null);
    }

    /**
     * Creates a {@link GameSession} instance of a network game over this machine's network session. The local player's commands go to the
     * session's outgoing sink. A session without local player has no command sink ({@link GameSession#findCommandSink()}). The network events are
     * those of the network session ({@link NetworkSession#getEvents()}).
     *
     * @param parent      the parent of the session's work scope
     * @param session     the network session of this machine
     * @param commands    the command types of the game by id
     * @param localPlayer the player of the person at this machine, or {@code null} for an observer
     * @return the created {@link GameSession} instance
     * @throws IllegalStateException if the parent scope is closed
     */
    public static @NotNull GameSession createNetwork(@NotNull WorkScope parent, @NotNull NetworkSession session,
                                                     @NotNull CommandRegistry<? extends CommandType<?>> commands, @Nullable Player localPlayer) {
        CommandSink outgoing = localPlayer != null ? session.getOutgoingSink() : null;

        return new GameSession(GameSession.Kind.NETWORK, openWork(parent), session, commands, localPlayer, outgoing, null, session,
                               session.getEvents());
    }

    /**
     * Creates a {@link GameSession} instance of a network game whose ticks the game's own network driver runs, without an engine
     * {@link NetworkSession}. The local player's commands go to the game's outgoing sink; the session reports the driver's status
     * ({@link GameSession#findNetworkStatus()}).
     * <p>
     * The driver calls {@link NetworkEvents#onDesynced} for every desync it detects and {@link NetworkEvents#onDeparted} once for the departure of
     * each participant. A driver without a status must not report the departure of the local participant.
     * <p>
     * If the departures of the status ({@link SessionStatus#getDepartures()}) contain a drop of the local participant, the shown game ends with
     * {@link SimulationEnd#DROPPED_REASON}. For a driver without a status the game reports that end itself ({@link GameStage#end}).
     *
     * @param parent      the parent of the session's work scope
     * @param driver      the game's network driver
     * @param commands    the command types of the game by id
     * @param localPlayer the player of the person at this machine, or {@code null} for an observer
     * @param outgoing    the sink of the local player's commands, or {@code null} for an observer
     * @param status      the status of the driver's network session, or {@code null} for a driver that reports none
     * @param events      the events of the network game, which the driver calls for its desyncs and departures
     * @return the created {@link GameSession} instance
     * @throws IllegalArgumentException if only one of the local player and the sink is {@code null}
     * @throws IllegalStateException    if the parent scope is closed
     */
    public static @NotNull GameSession createNetwork(@NotNull WorkScope parent, @NotNull SimulationDriver driver,
                                                     @NotNull CommandRegistry<? extends CommandType<?>> commands, @Nullable Player localPlayer,
                                                     @Nullable CommandSink outgoing, @Nullable SessionStatus status, @NotNull NetworkEvents events) {
        if ((localPlayer == null) != (outgoing == null)) {
            throw Exceptions.newIllegalArgumentException("Invalid network session: local player {0}, sink {1}", localPlayer, outgoing);
        }

        return new GameSession(GameSession.Kind.NETWORK, openWork(parent), driver, commands, localPlayer, outgoing, null, status, events);
    }

    private static @NotNull WorkScope openWork(@NotNull WorkScope parent) {
        return parent.openChild(GameSession.WORK_SCOPE_NAME);
    }


    private SessionFactory() {
    }
}
