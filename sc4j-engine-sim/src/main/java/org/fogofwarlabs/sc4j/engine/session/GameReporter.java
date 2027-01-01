package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.lockstep.PeerDeparture;
import org.fogofwarlabs.sc4j.engine.lockstep.SyncMismatch;
import org.fogofwarlabs.sc4j.engine.simulation.TickListener;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Calls the listeners of a {@link GameStage}: when a game is shown, changes its session or is left, for each tick, desync and departure of the shown
 * game and exactly once for each end. For a game that was shown and left while a scene opened, the call for the end is delayed until the result of
 * the opening is known.
 */
final class GameReporter implements TickListener {
    private final @NotNull List<@NotNull GameStageListener> listeners;

    private boolean opening;
    /**
     * Whether the shown game, or the last one, was shown during the current opening.
     */
    private boolean shownInOpening;
    /**
     * The end of a game that was shown and left during the current opening, while the listeners were not called for it.
     */
    private @Nullable SimulationEnd delayedEnd;

    /**
     * Creates a {@link GameReporter} instance without listeners and without an opening.
     */
    GameReporter() {
        this.listeners = new CopyOnWriteArrayList<>();

        this.opening        = false;
        this.shownInOpening = false;
        this.delayedEnd     = null;
    }

    /**
     * @return {@code true} if the shown game, or the last one, was shown during the current opening, {@code false} otherwise
     */
    boolean isShownInOpening() {
        return this.shownInOpening;
    }

    /**
     * Adds a listener after the others.
     *
     * @param listener the listener
     */
    void addListener(@NotNull GameStageListener listener) {
        this.listeners.add(listener);
    }

    /**
     * Removes a listener.
     *
     * @param listener the listener; a listener that was not added changes nothing
     */
    void removeListener(@NotNull GameStageListener listener) {
        this.listeners.remove(listener);
    }


    /**
     * Begins the opening of a scene. An opening that has not ended is ended first ({@link #endOpening}).
     */
    void beginOpening() {
        this.endOpening();

        this.opening = true;
    }

    /**
     * Ends the opening of a scene and reports the delayed end. Does nothing without an opening.
     */
    void endOpening() {
        this.opening        = false;
        this.shownInOpening = false;

        this.reportDelayedEnd();
    }

    /**
     * Begins the reports of the next shown game: reports the delayed end of the previous one and stores whether a scene is opening.
     */
    void beginGame() {
        this.reportDelayedEnd();

        this.shownInOpening = this.opening;
    }

    /**
     * Calls the listeners for a shown game.
     *
     * @param session the session of the game
     * @param pacer   the pacer of the game's ticks
     */
    void reportShown(@NotNull GameSession session, @NotNull SimulationPacer pacer) {
        for (GameStageListener listener : this.listeners) {
            listener.onShown(session, pacer);
        }
    }

    /**
     * Calls the listeners for a changed session, pacer or simulation of the shown game.
     *
     * @param session the current session of the game
     * @param pacer   the current pacer of the game's ticks
     */
    void reportSessionChange(@NotNull GameSession session, @NotNull SimulationPacer pacer) {
        for (GameStageListener listener : this.listeners) {
            listener.onSessionChanged(session, pacer);
        }
    }

    /**
     * Calls the listeners for a game that was left.
     */
    void reportLeft() {
        for (GameStageListener listener : this.listeners) {
            listener.onLeft();
        }
    }

    /**
     * Called after a tick ran, for the first time or again after a restore.
     *
     * @param game the game in its state after the tick
     * @param tick the tick, {@code 0} for the first
     */
    @Override
    public void onTick(@NotNull Game game, int tick) {
        int ran = game.getClock().getTick();

        for (GameStageListener listener : this.listeners) {
            listener.onTick(ran);
        }
    }

    /**
     * Calls the listeners for a desync of the shown game.
     *
     * @param mismatch    what was checked and did not match
     * @param tick        the tick about to run
     * @param desyncCount the number of desyncs of the game so far, this one included
     */
    void reportDesync(@NotNull SyncMismatch mismatch, int tick, int desyncCount) {
        for (GameStageListener listener : this.listeners) {
            listener.onDesynced(mismatch, tick, desyncCount);
        }
    }

    /**
     * Calls the listeners for the departure of another participant of the shown game.
     *
     * @param departure the departure
     * @param tick      the tick about to run
     */
    void reportDeparture(@NotNull PeerDeparture departure, int tick) {
        for (GameStageListener listener : this.listeners) {
            listener.onDeparted(departure, tick);
        }
    }

    /**
     * Calls the listeners for an end.
     *
     * @param end the end
     */
    void reportEnd(@NotNull SimulationEnd end) {
        for (GameStageListener listener : this.listeners) {
            listener.onEnded(end);
        }
    }

    /**
     * Reports the end of a game that is left without another end. If the game was shown during the current opening, the end is delayed.
     *
     * @param end the end with {@link SimulationEnd#LEFT_REASON}
     */
    void reportLeftEnd(@NotNull SimulationEnd end) {
        if (this.shownInOpening) {
            this.delayedEnd = end;
        } else {
            this.reportEnd(end);
        }
    }

    /**
     * Calls the listeners for the delayed end. Does nothing if no end is delayed.
     */
    void reportDelayedEnd() {
        SimulationEnd delayed = this.delayedEnd;

        if (delayed != null) {
            this.delayedEnd = null;

            this.reportEnd(delayed);
        }
    }

    /**
     * Removes the delayed end without a call of the listeners.
     *
     * @return {@code true} if an end was delayed, {@code false} otherwise
     */
    boolean discardDelayedEnd() {
        boolean delayed = this.delayedEnd != null;

        this.delayedEnd = null;

        return delayed;
    }
}
