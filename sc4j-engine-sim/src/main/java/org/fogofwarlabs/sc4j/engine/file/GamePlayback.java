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
 * Plays back a replay read by its format ({@link GameFileFormat#readPlayback}). {@link #createPlayer} creates the {@link ReplayPlayer}
 * that runs games of the replay, created by a {@link GameFactory}, with the replay's inputs up to the replay's end.
 * <p>
 * One playback plays any number of games, each from its own setup ({@link #createSetup}) and start ({@link #createStart}). By default a
 * start is a game created from {@link #createSetup()}, brought to the replay's start ({@link #restoreStart}), with the replay's inputs
 * ({@link #createInputs}) and end tick ({@link #getEndTick()}). A playback with its own inputs, end, tick listeners or setup ticks overrides
 * {@link #createStart} instead.
 */
public interface GamePlayback {
    /**
     * @return the setup of the recorded game
     */
    @NotNull GameSetup getSetup();

    /**
     * @return the first tick the recording did not record, or {@link ReplayEnd#UNKNOWN_TICK} if the start decides the end ({@link #createStart})
     */
    int getEndTick();


    /**
     * Creates the setup of one game of the replay.
     * <p>
     * The default returns {@link #getSetup()}.
     *
     * @return the setup of a new game
     */
    default @NotNull GameSetup createSetup() {
        return this.getSetup();
    }

    /**
     * Brings a game created from {@link #createSetup()}, before its first tick, to the replay's start, such as the state of a resumed game.
     * <p>
     * The default does nothing.
     *
     * @param game the game
     * @throws IllegalStateException if the game ran a tick already
     * @throws IOException           if the replay's start does not fit the game
     */
    default void restoreStart(@NotNull Game game) throws IOException {
    }

    /**
     * Creates the tick inputs that play the replay back on a game at the replay's start, counting mismatched state hash checkpoints.
     * <p>
     * The default throws.
     *
     * @return the created inputs
     * @throws UnsupportedOperationException if the playback creates its inputs with its start
     */
    default @NotNull PlaybackInputs createInputs() {
        throw Exceptions.newUnsupportedOperationException("The playback creates its inputs with its start.");
    }

    /**
     * Creates the start of one game of the replay: a new game at the replay's start, its simulation after any setup ticks and without inputs,
     * the replay's inputs and the replay's end.
     * <p>
     * The default creates a game from {@link #createSetup()}, brings it to the replay's start ({@link #restoreStart}) and returns it with
     * {@link #createInputs} up to {@link #getEndTick()}; the start closes the game. An override adds its tick listeners
     * ({@link Simulation#addTickListener}) before it runs setup ticks ({@link Simulation#setupTick()}, {@link TickListener#onSetupTick}); inputs
     * that compare checkpoints implement {@link PlaybackInputs}. Resources held outside the simulation are released by
     * {@link ReplayStart#close()}, which the player calls for each start it stops running.
     *
     * @param games creates the game from its setup
     * @return the created start
     * @throws IllegalArgumentException if the factory has no map of the replay
     * @throws IOException              if the replay's start does not fit the game
     */
    default @NotNull ReplayStart createStart(@NotNull GameFactory games) throws IOException {
        Game game = games.createGame(this.createSetup());

        try {
            this.restoreStart(game);

            return new ReplayStart(new Simulation(game), this.createInputs(), ReplayEnd.atTick(this.getEndTick()), game::close);
        } catch (IOException | RuntimeException | Error failure) {
            try {
                game.close();
            } catch (RuntimeException closeFailure) {
                failure.addSuppressed(closeFailure);
            }

            throw failure;
        }
    }

    /**
     * Creates the player of the replay over starts from {@link #createStart}. A seeking player creates another start for every seek back in a
     * game that cannot snapshot. The caller closes the player ({@link ReplayPlayer#close()}).
     * <p>
     * The default creates a player whose pause runs no tick ({@link ReplayPlayer.PauseMode#NO_TICKS}). A playback whose inputs act while
     * paused overrides it with another pause mode ({@link ReplayPlayer#ReplayPlayer(ReplayStart.Factory, ReplayPlayer.PauseMode, int)}).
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
