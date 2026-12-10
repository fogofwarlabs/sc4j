package org.fogofwarlabs.sc4j.engine.session;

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
 */
public final class GameSession {
    /**
     * Says where a session's commands come from.
     */
    public enum Kind {
        /**
         * A game on this machine: the local player's commands and the computer players' decisions.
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

    private final @NotNull SimulationDriver driver;
    private final @NotNull CommandRegistry<? extends CommandType<?>> commands;

    private final @Nullable Player localPlayer;
    private final @Nullable CommandSink commandSink;

    private final @Nullable SessionStatus networkStatus;

    /**
     * Creates a {@link GameSession} instance.
     *
     * @param kind          where the session's commands come from
     * @param driver        the driver of the game's simulation
     * @param commands      the command types of the game by id
     * @param localPlayer   the player of the person at this machine, or {@code null} for a session without local player
     * @param commandSink   the sink of the local player's commands, or {@code null} for a session without local player
     * @param networkStatus the status of the network session of a network game, or {@code null} for a session without one
     */
    GameSession(@NotNull Kind kind,
                @NotNull SimulationDriver driver,
                @NotNull CommandRegistry<? extends CommandType<?>> commands,
                @Nullable Player localPlayer,
                @Nullable CommandSink commandSink,
                @Nullable SessionStatus networkStatus) {
        this.kind = kind;

        this.driver   = driver;
        this.commands = commands;

        this.localPlayer = localPlayer;
        this.commandSink = commandSink;

        this.networkStatus = networkStatus;
    }

    /**
     * @return where the session's commands come from
     */
    public @NotNull Kind getKind() {
        return this.kind;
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
     * @return the player this machine plays, or {@code null} for a replay and an observer
     */
    public @Nullable Player getLocalPlayer() {
        return this.localPlayer;
    }

    /**
     * @return the sink of the local player's commands, or {@code null} for a replay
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
}
