package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.engine.lockstep.PeerDeparture;
import org.fogofwarlabs.sc4j.engine.lockstep.SyncMismatch;
import org.jetbrains.annotations.NotNull;

/**
 * Observes the games shown on a {@link GameStage}. The methods are called on the thread that runs the frames. The first call for a game is
 * {@link #onShown} and the last one is {@link #onLeft}; {@link #onEnded} is called between them, or after {@link #onLeft} for a game that was left
 * while a scene opened. {@link #onTick}, {@link #onSessionChanged} and, for a network game, {@link #onDesynced} and {@link #onDeparted} can be called
 * at any time between {@link #onShown} and {@link #onLeft}, also after the end, because the stage does not stop a game that ended.
 * <p>
 * A listener must not call a method that changes the stage, write state that the state hash or the state snapshot covers, issue a command or
 * throw an exception.
 */
public interface GameStageListener {
    /**
     * Called when a game was shown, before the first update of its pacer. The default does nothing.
     *
     * @param session the session of the game
     * @param pacer   the pacer that runs the game's ticks
     */
    default void onShown(@NotNull GameSession session, @NotNull SimulationPacer pacer) {
    }

    /**
     * Called when the shown game continues with another session, pacer or simulation: after {@link GameStage#show} of the same game
     * ({@link GameSession#isSameGame}) and after a replay restarted its simulation. The default does nothing.
     *
     * @param session the current session of the game
     * @param pacer   the current pacer of the game's ticks
     */
    default void onSessionChanged(@NotNull GameSession session, @NotNull SimulationPacer pacer) {
    }

    /**
     * Called after each tick of the shown game, including the ticks of a replay's seek and ticks that run again after a restore. One update can run
     * several ticks. The default does nothing.
     *
     * @param tick the number of ticks the game ran, this one included ({@link GameStage#getTick})
     */
    default void onTick(int tick) {
    }

    /**
     * Called for each desync that the shown network game detects ({@link NetworkEvents#onDesynced}). The default does nothing.
     *
     * @param mismatch    what was checked and did not match
     * @param tick        the tick about to run when the sync value was checked
     * @param desyncCount the number of desyncs of the game so far, this one included
     */
    default void onDesynced(@NotNull SyncMismatch mismatch, int tick, int desyncCount) {
    }

    /**
     * Called once for each other participant of the shown network game that departed ({@link NetworkEvents#onDeparted}). The departure of the local
     * participant is not reported. The default does nothing.
     *
     * @param departure the departure
     * @param tick      the tick about to run, the same on every machine
     */
    default void onDeparted(@NotNull PeerDeparture departure, int tick) {
    }

    /**
     * Called exactly once for each game that ended: for the first end of a shown game, or for an end passed to {@link GameStage#end} while no game
     * is shown. A replay that went back before its end can end again, which is another call. During the call
     * {@link GameStage#findEnd} returns the end and {@link GameStage#getTick} the number of ticks of that game. {@link GameStage#findSession}
     * returns its session if the game is still shown. The default does nothing.
     * <p>
     * If {@link GameStage#end} is called during a tick, this call can precede the {@link #onTick} call of that tick. For a game that was shown and
     * left while a scene opened, the call follows {@link #onLeft} when the result of the opening is known ({@link GameStage#beginOpening}).
     *
     * @param end the end
     */
    default void onEnded(@NotNull SimulationEnd end) {
    }

    /**
     * Called after the shown game was removed from the stage ({@link GameStage#leave}). Its session is still open, and {@link GameStage#findSession}
     * returns {@code null}. The default does nothing.
     */
    default void onLeft() {
    }
}
