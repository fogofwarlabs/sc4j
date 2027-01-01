package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Stores the game that a client shows, detects how it ended ({@link #findEnd}) and calls the {@link GameStageListener}s. It changes neither the
 * pace of the game nor the client time, opens no window and starts no thread.
 * <p>
 * All methods are called on the thread that runs the frames. There are two callers:
 * <ul>
 *     <li>The code that runs a game calls {@link #show} when the game opens, {@link #leave} when it is left and {@link #end} for an end that the
 *     stage does not detect, at any point of a frame. {@link #end} can also be called during a tick.</li>
 *     <li>The frame loop calls {@link #beginUpdate} before the update of the scene and {@link #endUpdate} after it, in each frame. It also calls
 *     {@link #beginOpening} before a scene opens and {@link #endOpening} or {@link #failOpening} after it.</li>
 * </ul>
 * <p>
 * <b>Ends.</b> Each shown game has at most one end; later ends are ignored, except that {@link #failOpening} replaces the end of a game that was
 * shown and left while its scene opened. A replay that goes back before its end has no end until it ends again. {@link #endUpdate} and
 * {@link #leave} detect these ends: {@link SimulationEnd#ERROR_REASON} for a failed simulation, {@link SimulationEnd#STALLED_REASON} if a
 * {@link org.fogofwarlabs.sc4j.engine.game.tick.StalledTickException} failed it, {@link SimulationEnd#OUTCOME_REASON} for a decided local game with
 * participants, {@link SimulationEnd#FINISHED_REASON} for a replay whose {@link ReplayPlayer} ({@link GameSession#findReplayPlayer()}) reached the
 * replay's end, and {@link SimulationEnd#DROPPED_REASON} for an undecided network game whose status reports that the other participants dropped the
 * local one ({@link SessionStatus#getDepartures()}). The outcome of a network game is evaluated only in {@link #leave} and after such a drop. The
 * stage does not stop a game that ended.
 */
public final class GameStage {
    private final @NotNull GameReporter reporter;

    private @Nullable ShownGame shown;
    private @Nullable SimulationEnd end;
    private int lastTick;

    /**
     * Creates a {@link GameStage} instance without a game and without listeners.
     */
    public GameStage() {
        this.reporter = new GameReporter();

        this.shown    = null;
        this.end      = null;
        this.lastTick = 0;
    }

    /**
     * @return the session of the shown game, also after its end, or {@code null} while none is shown
     */
    public @Nullable GameSession findSession() {
        ShownGame game = this.shown;

        return game != null ? game.getSession() : null;
    }

    /**
     * Returns the number of ticks the shown game ran ({@link Simulation#getTick()}). After {@link #leave} the last number is returned until the
     * next game is shown.
     *
     * @return the number of ticks, {@code 0} before the first game and after a game that could not start
     */
    public int getTick() {
        ShownGame game = this.shown;

        return game != null ? game.getSession().getSimulation().getTick() : this.lastTick;
    }

    /**
     * @return the end of the shown game, or the last end while none is shown; {@code null} if the shown game did not end, if it is a replay that
     *         went back before its end, or if no end is known
     */
    public @Nullable SimulationEnd findEnd() {
        SimulationEnd known = this.end;
        ShownGame game = this.shown;

        return known != null && game != null && game.isBeforeEnd(known) ? null : known;
    }

    /**
     * Adds a listener after the others. A listener added during a call of the listeners is called from the next call on.
     *
     * @param listener the listener
     */
    public void addListener(@NotNull GameStageListener listener) {
        this.reporter.addListener(listener);
    }

    /**
     * Removes a listener.
     *
     * @param listener the listener; a listener that was not added changes nothing
     */
    public void removeListener(@NotNull GameStageListener listener) {
        this.reporter.removeListener(listener);
    }


    /**
     * Sets the shown game. Must be called before the first update of the pacer. A previously shown game is left first ({@link #leave}).
     * <p>
     * If the session plays the same game as the shown one ({@link GameSession#isSameGame}), only the session and the pacer are replaced and the end
     * is kept. A replay that a seek back restarts within its {@link ReplayPlayer} needs no call.
     *
     * @param session the session of the game
     * @param pacer   the pacer that runs the game's ticks
     */
    public void show(@NotNull GameSession session, @NotNull SimulationPacer pacer) {
        ShownGame previous = this.shown;

        if (previous != null && previous.getSession().isSameGame(session)) {
            this.followSession(previous, session, pacer);

            return;
        }

        this.leave();
        this.reporter.beginGame();

        this.shown = new ShownGame(this.reporter, session, pacer);
        this.end   = null;

        this.reporter.reportShown(session, pacer);
    }

    /**
     * Removes the shown game. Must be called before its session is closed. If the game has no end, its end is set: the detected one, or one with
     * {@link SimulationEnd#LEFT_REASON}. The end is kept. Does nothing while no game is shown.
     */
    public void leave() {
        ShownGame game = this.shown;

        if (game == null) {
            return;
        }

        this.followSession(game, game.getSession(), game.getPacer());

        if (this.findEnd() == null) {
            SimulationEnd found = game.findEnd(true);

            if (found != null) {
                this.end(found);
            } else {
                this.end = new SimulationEnd.Builder(SimulationEnd.LEFT_REASON).setMessage("The game was left.").build();

                this.reporter.reportLeftEnd(this.end);
            }
        }

        this.lastTick = game.getSession().getSimulation().getTick();
        this.shown    = null;

        game.release();

        this.reporter.reportLeft();
    }

    /**
     * Sets an end that the stage does not detect. If the shown game already has an end, the call does nothing. While no game is shown, for example
     * after a game could not start, the end replaces the stored one. The listeners are called last ({@link GameStageListener#onEnded}).
     *
     * @param end the end
     */
    public void end(@NotNull SimulationEnd end) {
        if (this.shown != null && this.findEnd() != null) {
            return;
        }

        this.reporter.reportDelayedEnd();

        this.end = end;

        if (this.shown == null) {
            this.lastTick = 0;
        }

        this.reporter.reportEnd(end);
    }


    /**
     * Begins the opening of a scene, or of other code that can show a game and fail. An opening that has not ended is ended first
     * ({@link #endOpening}).
     * <p>
     * If a game is shown and left during the opening and its end has the reason {@link SimulationEnd#LEFT_REASON}, the listeners are not called for
     * this end until the result of the opening is known: {@link #endOpening} reports it and {@link #failOpening} replaces it. {@link #findEnd}
     * returns it immediately.
     */
    public void beginOpening() {
        this.reporter.beginOpening();
    }

    /**
     * Ends the opening of a scene that did not fail. Calls the listeners for the end of a game that was shown and left during the opening, if they
     * were not called yet. Does nothing without an opening.
     */
    public void endOpening() {
        this.reporter.endOpening();
    }

    /**
     * Ends the opening of a scene that failed. The game of the scene gets the supplied end:
     * <ul>
     *     <li>a game that was shown during the opening and is still shown ends and is left;</li>
     *     <li>for a game that was shown and left during the opening the end replaces the one with {@link SimulationEnd#LEFT_REASON};</li>
     *     <li>if no game is shown and none was shown during the opening, the end is set as for a game that could not start ({@link #end}).</li>
     * </ul>
     * A game of the scene that ended for another reason keeps its end, and a game that was shown before the opening is not changed.
     *
     * @param end the end, for example of a failure ({@link SimulationEnd#ofFailure})
     */
    public void failOpening(@NotNull SimulationEnd end) {
        boolean sceneGame = this.reporter.isShownInOpening();
        boolean replaced = this.reporter.discardDelayedEnd();

        this.reporter.endOpening();

        if (replaced) {
            this.end = end;

            this.reporter.reportEnd(end);
        } else if (sceneGame == (this.shown != null)) {
            this.end(end);
            this.leave();
        }
    }


    /**
     * Begins the update of the frame. Must be called before the scene's update. If a replay restarted its simulation since the last call, the ticks
     * of the new simulation are reported from here on.
     */
    public void beginUpdate() {
        ShownGame game = this.shown;

        if (game != null) {
            this.followSession(game, game.getSession(), game.getPacer());
        }
    }

    /**
     * Ends the update of the frame. Must be called after the scene's update returned. Detects the end of the game, and removes the end of a replay
     * that went back before it.
     */
    public void endUpdate() {
        ShownGame game = this.shown;

        if (game == null) {
            return;
        }

        this.followSession(game, game.getSession(), game.getPacer());

        this.end = this.findEnd();

        SimulationEnd found = this.end == null ? game.findEnd(false) : null;

        if (found != null) {
            this.end(found);
        }
    }

    /**
     * Sets the current session and pacer of the shown game and calls the listeners if one of them or the simulation changed.
     */
    private void followSession(@NotNull ShownGame game, @NotNull GameSession session, @NotNull SimulationPacer pacer) {
        if (game.follow(session, pacer)) {
            this.reporter.reportSessionChange(session, pacer);
        }
    }
}
