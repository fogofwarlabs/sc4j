package org.fogofwarlabs.sc4j.engine.file;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameFactory;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.session.ReplayEnd;
import org.fogofwarlabs.sc4j.engine.session.ReplayPlayer;
import org.fogofwarlabs.sc4j.engine.session.ReplayStart;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.TickListener;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Plays back a replay file read by its format ({@link GameFileFormat#readPlayback}): {@link #createPlayer} creates the {@link ReplayPlayer} that
 * runs a game of the replay with the replay's inputs to the replay's end, on games a {@link GameFactory} creates with the mod's game definition.
 * A headless task, a client and a server play a replay of any format through it.
 * <p>
 * One playback plays any number of games: each game starts from a setup of its own ({@link #createSetup}), brought to the replay's start
 * ({@link #createStart}). A seeking player creates another game the same way for every seek back of a game that cannot snapshot.
 * <p>
 * By default a game's start is a game created from {@link #createSetup()}, brought to the replay's start ({@link #restoreStart}), with the
 * replay's inputs ({@link #createInputs}) and its end tick ({@link #getEndTick()}). A game whose playback drives itself, with inputs that also
 * decide the end, a tick listener of its own, setup ticks before the first regular tick or a setup that carries start state its startup shares,
 * creates its start itself ({@link #createStart}) and needs neither {@link #restoreStart} nor {@link #createInputs}.
 */
public interface GamePlayback {
    /**
     * @return the setup of the recorded game, which a file list or a viewer shows: its map and players
     */
    @NotNull GameSetup getSetup();

    /**
     * @return the tick the recording ended at, the first tick it did not record, or {@link ReplayEnd#UNKNOWN_TICK} if the playback's own start decides its end ({@link #createStart})
     */
    int getEndTick();


    /**
     * Creates the setup of one game of the replay: each game the playback plays is created from a setup of its own.
     * <p>
     * The default returns {@link #getSetup()}: a setup that carries no start state of its own serves every game.
     *
     * @return the setup of a new game
     */
    default @NotNull GameSetup createSetup() {
        return this.getSetup();
    }

    /**
     * Brings a game created from {@link #createSetup()}, before its first tick, to the replay's start, such as the state a recording of a resumed
     * game started from.
     * <p>
     * The default does nothing: the replay starts where a game created from its setup starts.
     *
     * @param game the game
     * @throws IllegalStateException if the game ran a tick already
     * @throws IOException           if the replay's start does not fit the game
     */
    default void restoreStart(@NotNull Game game) throws IOException {
    }

    /**
     * Creates the tick inputs that play the replay back in the simulation of a game brought to the replay's start, counting the state hash
     * checkpoints the replayed game does not reach.
     * <p>
     * The default refuses: a playback whose start brings its own inputs ({@link #createStart}) creates none here.
     *
     * @return the created inputs
     * @throws UnsupportedOperationException if the playback creates its inputs with its start
     */
    default @NotNull PlaybackInputs createInputs() {
        throw Exceptions.newUnsupportedOperationException("The playback creates its inputs with its start.");
    }

    /**
     * Creates the start of one game of the replay: a new game at the replay's start, its simulation after the game's setup ticks and without
     * inputs, the replay's inputs and the replay's end.
     * <p>
     * The default creates a game from {@link #createSetup()}, brings it to the replay's start ({@link #restoreStart}) and returns it with the
     * replay's inputs ({@link #createInputs}) up to {@link #getEndTick()}. A game whose playback drives itself creates the simulation of the game
     * ({@link Simulation}), adds its tick listeners ({@link Simulation#addTickListener}), which then hear the setup ticks too
     * ({@link TickListener#onSetupTick}), runs its setup ticks on it ({@link Simulation#setupTick()}) and returns it with its own inputs and end;
     * inputs that compare checkpoints implement {@link PlaybackInputs} ({@link ReplayPlayer#getMismatchCount()}). A listener added to the
     * returned simulation hears none of the start's setup ticks. A game that holds resources outside the simulation, such as an open stream of
     * its inputs, returns a start with the action that releases them ({@link ReplayStart#close()}); the player closes each start it no longer
     * runs.
     *
     * @param games creates the game from its setup
     * @return the created start
     * @throws IllegalArgumentException if the factory has no map of the replay
     * @throws IOException              if the replay's start does not fit the game
     */
    default @NotNull ReplayStart createStart(@NotNull GameFactory games) throws IOException {
        Game game = games.createGame(this.createSetup());

        this.restoreStart(game);

        return new ReplayStart(new Simulation(game), this.createInputs(), ReplayEnd.atTick(this.getEndTick()));
    }

    /**
     * Creates the player of the replay: the driver that the engine's replay task and replay scene run, over the start of a new game
     * ({@link #createStart}). A seeking player creates another start for every seek back of a game that cannot snapshot; a forward-only player
     * ({@link ReplayPlayer#FORWARD_ONLY}), which the replay task asks for, runs the simulation directly and records every tick. The caller
     * closes the player when the playback ends ({@link ReplayPlayer#close()}).
     * <p>
     * The default creates a player whose pause runs no tick ({@link ReplayPlayer.PauseMode#NO_TICKS}). A playback whose inputs act while paused
     * creates the player with its own pause mode and the interval it is asked for
     * ({@link ReplayPlayer#ReplayPlayer(ReplayStart.Factory, ReplayPlayer.PauseMode, int)}).
     *
     * @param games            creates the games of the playback from their setups
     * @param snapshotInterval the ticks between two snapshots of the player's timeline, at least {@code 1}, or {@link ReplayPlayer#FORWARD_ONLY}
     * @return the created player
     * @throws IllegalArgumentException if the factory has no map of the replay or the interval is negative
     * @throws IOException              if the replay's start does not fit the game
     */
    default @NotNull ReplayPlayer createPlayer(@NotNull GameFactory games, int snapshotInterval) throws IOException {
        return new ReplayPlayer(() -> this.createStart(games), ReplayPlayer.PauseMode.NO_TICKS, snapshotInterval);
    }
}
