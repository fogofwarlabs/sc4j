package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.base.work.WorkScope;
import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameSource;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.SimulationDriver;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds one game that this machine runs, without presentation: the game's {@link Simulation}, the {@link SimulationDriver} that decides when
 * its ticks run, the game's command types ({@link GameSource#getCommands()}), the local player and the {@link CommandSink} of the local
 * player's commands. The {@link SessionFactory} creates sessions.
 * <p>
 * The caller runs the game with {@link #runTick} at the pace it chooses, for example through a {@link SimulationPacer}.
 * <p>
 * The session owns the work scope of the game ({@link #getWork()}): the work started for the game runs in it and ends when the session
 * closes ({@link #close()}), at the end of the game. The driver runs its data-parallel work, such as the captures of its timeline, on the
 * scope's compute lane while the session is open ({@link SimulationDriver#setCompute}).
 */
public final class GameSession implements AutoCloseable {
    /**
     * The name of the game's work scope under its parent scope.
     */
    public static final @NotNull String WORK_SCOPE_NAME = "game";

    /**
     * Says where a session's commands come from.
     */
    public enum Kind {
        /**
         * A game on this machine: the local player's commands, if it has one, and the computer players' decisions.
         */
        LOCAL,
        /**
         * A recorded game: every command comes from the replay; there is no local player.
         */
        REPLAY,
        /**
         * A network game: every player's commands, the local player's included, arrive with the turns of the network session.
         */
        NETWORK
    }

    private final @NotNull Kind kind;
    private final @NotNull WorkScope work;

    private final @NotNull SimulationDriver driver;
    private final @NotNull CommandRegistry<? extends CommandType<?>> commands;

    private final @Nullable Player localPlayer;
    private final @Nullable CommandSink commandSink;

    private final @Nullable SessionStatus networkStatus;

    /**
     * Creates a {@link GameSession} instance.
     *
     * @param kind          where the session's commands come from
     * @param work          the work scope of the game, which the session closes
     * @param driver        the driver of the game's simulation
     * @param commands      the command types of the game by id
     * @param localPlayer   the player of the person at this machine, or {@code null} for a session without local player
     * @param commandSink   the sink of the local player's commands, or {@code null} for a session without local player
     * @param networkStatus the status of the network session of a network game, or {@code null} for a session without one
     */
    GameSession(@NotNull Kind kind,
                @NotNull WorkScope work,
                @NotNull SimulationDriver driver,
                @NotNull CommandRegistry<? extends CommandType<?>> commands,
                @Nullable Player localPlayer,
                @Nullable CommandSink commandSink,
                @Nullable SessionStatus networkStatus) {
        this.kind = kind;
        this.work = work;

        this.driver   = driver;
        this.commands = commands;

        this.localPlayer = localPlayer;
        this.commandSink = commandSink;

        this.networkStatus = networkStatus;

        driver.setCompute(work.getCompute());
    }

    /**
     * @return where the session's commands come from
     */
    public @NotNull Kind getKind() {
        return this.kind;
    }

    /**
     * @return the work scope of the game: the tasks and threads that belong to the game, which end when the session closes
     */
    public @NotNull WorkScope getWork() {
        return this.work;
    }

    /**
     * @return the game
     */
    public @NotNull Game getGame() {
        return this.driver.getSimulation().getGame();
    }

    /**
     * @return the simulation of the game
     */
    public @NotNull Simulation getSimulation() {
        return this.driver.getSimulation();
    }

    /**
     * @return the driver that decides when the game's ticks run
     */
    public @NotNull SimulationDriver getDriver() {
        return this.driver;
    }

    /**
     * @return the command types of the game by id
     */
    public @NotNull CommandRegistry<? extends CommandType<?>> getCommands() {
        return this.commands;
    }

    /**
     * @return the player this machine plays, or {@code null} for a replay, an observer and a local game without local player
     */
    public @Nullable Player getLocalPlayer() {
        return this.localPlayer;
    }

    /**
     * @return the sink of the local player's commands, or {@code null} for a session without local player
     */
    public @Nullable CommandSink getCommandSink() {
        return this.commandSink;
    }

    /**
     * @return the status of the network session, or {@code null} for a session without one
     */
    public @Nullable SessionStatus getNetworkStatus() {
        return this.networkStatus;
    }


    /**
     * Runs the next tick of the game if its driver lets it run.
     *
     * @return {@code true} if a new tick ran, {@code false} otherwise
     */
    public boolean runTick() {
        return this.driver.runTick();
    }


    /**
     * Ends the session's work: clears the driver's compute lane and closes the game's work scope, which stops the tasks and threads started for
     * the game. Closing again does nothing.
     */
    @Override
    public void close() {
        this.driver.setCompute(null);
        this.work.close();
    }
}
