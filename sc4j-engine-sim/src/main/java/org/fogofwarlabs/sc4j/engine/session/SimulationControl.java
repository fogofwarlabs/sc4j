package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.simulation.SimulationDriver;
import org.fogofwarlabs.sc4j.engine.simulation.SimulationState;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.concurrent.TimeUnit;

/**
 * Controls the ticks of the game shown on a {@link GameStage} and the client time. It holds a game before its first tick, runs ticks on request
 * ({@link #advance}) and ends the hold ({@link #resume}). It opens no window, starts no thread and reads no clock; the frame loop passes the host
 * time to it.
 * <p>
 * The control is a {@link GameStageListener} of the stage. A client creates it before other listeners are added, so it is the first one: when the
 * other listeners are called for a shown game, the game is held, and when they are called for an end, the game is held and the advance is stopped.
 * <p>
 * All methods except {@link #getTickTimeLimit()} are called on the thread that runs the frames. There are two callers:
 * <ul>
 *     <li>The code that controls the game calls {@link #hold}, {@link #resume}, {@link #advance}, {@link #saveState} and {@link #restoreState}
 *     between two frames.</li>
 *     <li>The frame loop calls, in each frame and in this order:
 *     <ol>
 *         <li>{@link #beginFrame} once, before the client time of the frame is read;</li>
 *         <li>{@link #getTime} for each read of the client time; a {@link GameStage#show} call within the frame can change the value;</li>
 *         <li>{@link GameStage#beginUpdate}, the update of the scene, whose {@link SimulationPacer#update} runs the granted tick, and
 *         {@link GameStage#endUpdate};</li>
 *         <li>{@link #endUpdate} once, after the update of the stage;</li>
 *         <li>{@link #isFrameDrawn}, then the drawing, which can be skipped if the result is {@code false};</li>
 *         <li>{@link #endFrame} once, also if the drawing was skipped. It marks a stopped advance as done.</li>
 *     </ol></li>
 * </ul>
 * <p>
 * <b>Client time.</b> The client time follows the host time at a constant offset, or it is held ({@link #isTimeHeld}). It is held while the
 * shown game is held, or has ended and {@link #resume} was not called after the end. It follows the host time again after the game is left, and
 * never decreases. {@link GameStage#show} of a held game sets it to the next multiple of ten minutes. It keeps this value until the first update of
 * the game's pacer; after that an advance adds the length of each tick in the frame that runs it, or in several frames if
 * {@link #setMaximumFrameTime} limits the time of a frame. A frame runs at most one tick of an advance. An untimed tick adds the time that
 * {@link UntimedTicks#getClientMicroseconds} returns.
 * <p>
 * <b>Ticks.</b> A tick of an advance counts as run if the scene updated the pacer and {@link SimulationDriver#getPresentTick()} increased; ticks of
 * a paused game count. If the number of ticks did not increase, the advance stops with {@link SimulationAdvance.Stop#BLOCKED}. During a seek of a
 * replay, which runs ticks without the pacer, no tick is granted and the client time does not change. An advance adds the length of its first tick
 * in full, also if the previous advance stopped before that tick ran.
 * <p>
 * <b>Network games.</b> A tick of a network game ({@link GameSession.Kind#NETWORK}) that did not run, for example because the turns of another
 * participant did not arrive, does not stop the advance. It is granted again in each frame, without more client time, until it runs or the advance
 * stops for another reason such as its time limit ({@link SimulationAdvance#getTimeLimit()}). The network session receives and answers the messages
 * of the other participants in each update of the scene, also while the game is held. {@link #isTickDelayed()} returns whether a granted tick did not
 * run. While a tick is delayed, one frame in each {@value #DELAY_DRAW_INTERVAL_MILLIS} ms of host time must be drawn ({@link #isFrameDrawn}),
 * so the client can show for whom it waits. If the other participants dropped this client, the game ends ({@link SimulationEnd#DROPPED_REASON}),
 * which stops the advance.
 * <p>
 * <b>Tick time limit.</b> The control stores the time limit of the ticks ({@link #getTickTimeLimit()}), which a {@link TickWatch} reads on its own
 * thread to request the end of a tick that exceeds it. A new limit applies from the next {@link #beginFrame} or {@link GameStage#show}.
 * <p>
 * <b>Shown games.</b> A shown game is held unless {@link #resume} was called while no game was shown; a pending advance runs its ticks in it.
 * {@link GameStage#show} of the same game keeps the hold, the client time and a running advance. An end holds the shown game and the client time and
 * stops an advance with {@link SimulationAdvance.Stop#ENDED}; a tick that is running at that point is counted for the advance. The next shown game is
 * held, also if {@link #resume} was called for the ended one. When a game is left, its pacer is no longer held, and the client time follows the
 * host time from its current value. After a game that ended with {@link SimulationEnd#LEFT_REASON} is left, the state is {@link State#LOADING} and
 * an advance is pending until the next game is shown.
 */
public final class SimulationControl {
    /**
     * The value of {@link #setMaximumFrameTime} for no limit.
     */
    public static final long NO_FRAME_TIME_LIMIT = 0L;

    /**
     * The host time between two drawn frames of a delayed tick, and from the start of the delay to the first of them.
     */
    private static final long DELAY_DRAW_INTERVAL_MILLIS = 100L;

    /**
     * Names the states of a {@link SimulationControl}.
     */
    public enum State {
        /**
         * No game is shown, and there is no last end or its reason is {@link SimulationEnd#LEFT_REASON}, for example in the menus and while a
         * game loads.
         */
        LOADING,
        /**
         * The shown game is held and no advance runs.
         */
        HELD,
        /**
         * The shown game is held and an advance runs.
         */
        ADVANCING,
        /**
         * The shown game is not held.
         */
        RUNNING,
        /**
         * The shown game ended, or no game is shown and the reason of the last end is not {@link SimulationEnd#LEFT_REASON}.
         */
        ENDED
    }

    /**
     * Holds the games that the stage shows and stops the advance at their ends.
     */
    private final class StageListener implements GameStageListener {
        /**
         * Called when a game was shown, before the first update of its pacer.
         * <p>
         * Holds the game and sets the client time to the next start time, unless the hold was ended before.
         *
         * @param session the session of the game
         * @param pacer   the pacer that runs the game's ticks
         */
        @Override
        public void onShown(@NotNull GameSession session, @NotNull SimulationPacer pacer) {
            SimulationControl.this.startGame(new PacedGame(session, pacer));
        }

        /**
         * Called when the shown game continues with another session, pacer or simulation: after {@link GameStage#show} of the same game
         * ({@link GameSession#isSameGame}) and after a replay restarted its simulation.
         *
         * @param session the current session of the game
         * @param pacer   the current pacer of the game's ticks
         */
        @Override
        public void onSessionChanged(@NotNull GameSession session, @NotNull SimulationPacer pacer) {
            SimulationControl.this.replaceSession(session, pacer);
        }

        /**
         * Called exactly once for each game that ended: for the first end of a shown game, or for an end passed to {@link GameStage#end} while no
         * game is shown. A replay that went back before its end can end again, which is another call. During the call
         * {@link GameStage#findEnd} returns the end and {@link GameStage#getTick} the number of ticks of that game.
         * {@link GameStage#findSession} returns its session if the game is still shown.
         * <p>
         * If {@link GameStage#end} is called during a tick, this call can precede the {@link #onTick} call of that tick. For a game that was shown
         * and left while a scene opened, the call follows {@link #onLeft} when the result of the opening is known
         * ({@link GameStage#beginOpening}).
         *
         * @param end the end
         */
        @Override
        public void onEnded(@NotNull SimulationEnd end) {
            SimulationControl.this.stopGame();
        }

        /**
         * Called after the shown game was removed from the stage ({@link GameStage#leave}). Its session is still open, and
         * {@link GameStage#findSession} returns {@code null}.
         */
        @Override
        public void onLeft() {
            SimulationControl.this.removeGame();
        }
    }

    private final @NotNull GameStage stage;

    private final @NotNull ClientClock clock;
    private final @NotNull TickStep step;
    private long maximumFrameMicroseconds;

    private @Nullable PacedGame game;
    private boolean holding;

    private @Nullable SimulationAdvance advance;
    private boolean drawSkippable;
    private boolean tickDelayed;
    /**
     * The host time from which the next frame of a delayed tick is drawn.
     */
    private long delayDrawHostTime;

    private volatile long tickTimeLimit;

    /**
     * Creates a {@link SimulationControl} instance whose client time is the host time and adds its listener to the stage. Each shown game is held
     * unless {@link #resume} is called while no game is shown.
     *
     * @param stage the stage of the client, which shows no game
     * @throws IllegalStateException if the stage shows a game
     */
    public SimulationControl(@NotNull GameStage stage) {
        if (stage.findSession() != null) {
            throw Exceptions.newIllegalStateException("The stage shows a game.");
        }

        this.stage = stage;

        this.clock                    = new ClientClock();
        this.step                     = new TickStep();
        this.maximumFrameMicroseconds = Long.MAX_VALUE;

        this.game    = null;
        this.holding = true;

        this.advance           = null;
        this.drawSkippable     = false;
        this.tickDelayed       = false;
        this.delayDrawHostTime = 0L;

        this.tickTimeLimit = SimulationAdvance.NO_TIME_LIMIT;

        stage.addListener(new StageListener());
    }

    /**
     * @return the current state
     */
    public @NotNull State getState() {
        PacedGame shown = this.game;

        if (this.isEnded()) {
            return State.ENDED;
        }

        if (shown == null) {
            return State.LOADING;
        }

        if (!this.holding) {
            return State.RUNNING;
        }

        return this.findRunningAdvance() != null ? State.ADVANCING : State.HELD;
    }

    /**
     * @return the advance that is not done yet, also if it already stopped, or {@code null} if there is none
     */
    public @Nullable SimulationAdvance findAdvance() {
        return this.advance;
    }

    /**
     * Returns the client time at a host time. The call changes nothing.
     *
     * @param hostTime the host time in milliseconds, that of the frame ({@link #beginFrame}) or a later one
     * @return the client time in milliseconds, the same for every host time while the client time is held
     */
    public long getTime(long hostTime) {
        return this.clock.getTime(hostTime);
    }

    /**
     * @return {@code true} if the client time is held and changes only through an advance, {@code false} otherwise
     */
    public boolean isTimeHeld() {
        return this.clock.isHeld();
    }

    /**
     * Returns whether the running advance is delayed by the other participants of a network game: the last frame granted a tick that did not run
     * ({@link #endUpdate}).
     *
     * @return {@code true} if an advance runs and its granted tick did not run, {@code false} otherwise
     */
    public boolean isTickDelayed() {
        return this.tickDelayed && this.findRunningAdvance() != null;
    }

    /**
     * Returns the time limit of the ticks that run now. The limit is that of the running advance ({@link SimulationAdvance#getTickTimeLimit()}),
     * otherwise {@link SimulationAdvance#DEFAULT_TICK_TIME_LIMIT}. The control does not measure the time and does not end a tick.
     * <p>
     * Can be called on any thread.
     *
     * @return the limit in milliseconds, or {@link SimulationAdvance#NO_TIME_LIMIT} while no game is shown and if the advance has no limit for its ticks
     */
    public long getTickTimeLimit() {
        return this.tickTimeLimit;
    }

    /**
     * @return the maximum client time that one frame of an advance adds in milliseconds, or {@link #NO_FRAME_TIME_LIMIT}
     */
    public long getMaximumFrameTime() {
        long microseconds = this.maximumFrameMicroseconds;

        return microseconds == Long.MAX_VALUE ? NO_FRAME_TIME_LIMIT : TimeUnit.MICROSECONDS.toMillis(microseconds);
    }

    /**
     * Sets the maximum client time that one frame of an advance adds. The length of a longer tick is added in several frames, and the tick runs in
     * the last of them. Without a limit, which is the default, the length of a tick is added in the frame that runs it. The value applies to the
     * shown game and to all later ones.
     *
     * @param millis the time in milliseconds, or {@link #NO_FRAME_TIME_LIMIT}
     * @throws IllegalArgumentException if the time is negative
     */
    public void setMaximumFrameTime(long millis) {
        if (millis < 0L) {
            throw Exceptions.newIllegalArgumentException("Invalid maximum time of a frame: {0}", millis);
        }

        this.maximumFrameMicroseconds = millis == NO_FRAME_TIME_LIMIT ? Long.MAX_VALUE : TimeUnit.MILLISECONDS.toMicros(millis);
    }

    /**
     * Checks whether the frame must be drawn. The result is valid between {@link #endUpdate} and {@link #endFrame}. The drawing can be skipped
     * only if an advance is still running after the update and the pacer of the shown game was updated in an earlier frame. While the tick of the
     * advance is delayed ({@link #isTickDelayed()}), one frame in each {@value #DELAY_DRAW_INTERVAL_MILLIS} ms of host time must be drawn, the
     * first one this time after the start of the delay.
     *
     * @return {@code true} if the frame must be drawn, {@code false} otherwise
     */
    public boolean isFrameDrawn() {
        return !this.drawSkippable || this.findRunningAdvance() == null || this.isDelayDrawDue();
    }

    /**
     * Checks whether the state is {@link State#ENDED}. An end with {@link SimulationEnd#LEFT_REASON} counts only while a game is shown.
     */
    private boolean isEnded() {
        SimulationEnd known = this.stage.findEnd();

        return known != null && (this.game != null || !known.getReason().equals(SimulationEnd.LEFT_REASON));
    }

    /**
     * Checks whether the tick of the frame is delayed and the time of the next drawn frame of the delay is reached.
     */
    private boolean isDelayDrawDue() {
        return this.tickDelayed && this.clock.getHostTime() >= this.delayDrawHostTime;
    }

    private @Nullable SimulationAdvance findRunningAdvance() {
        SimulationAdvance current = this.advance;

        return current != null && current.findStop() == null ? current : null;
    }


    /**
     * Holds the shown game between two ticks and holds the client time at its current value. An advance stops with
     * {@link SimulationAdvance.Stop#CANCELLED}, also if it is pending. In {@link State#LOADING} the next shown game is held. In
     * {@link State#ENDED} the call does nothing.
     */
    public void hold() {
        PacedGame shown = this.game;

        if (this.isEnded()) {
            return;
        }

        this.holding = true;

        this.stopAdvance(SimulationAdvance.Stop.CANCELLED);

        if (shown != null) {
            this.clock.hold();
            shown.getPacer().setHeld(true);
        }
    }

    /**
     * Ends the hold of the shown game: its pacer runs the ticks, starting without owed time, and the client time follows the host time from its
     * current value. An advance stops with {@link SimulationAdvance.Stop#CANCELLED}. In {@link State#LOADING} the next shown game is not held. In
     * {@link State#ENDED} only the hold of the client time ends; the game stays held and the next shown game is held.
     */
    public void resume() {
        PacedGame shown = this.game;

        this.stopAdvance(SimulationAdvance.Stop.CANCELLED);

        if (!this.isEnded()) {
            this.holding = false;

            if (shown != null) {
                shown.getPacer().setHeld(false);
            }
        }

        this.clock.release();
    }

    /**
     * Saves the state of the held game ({@link SimulationDriver#saveState()}), to which {@link #restoreState} goes back. The caller closes the state.
     *
     * @return the created {@link SimulationState} instance
     * @throws IllegalStateException if the state is not {@link State#HELD} or the game cannot save a state
     */
    public @NotNull SimulationState saveState() {
        return this.requireHeldGame().getSession().getDriver().saveState();
    }

    /**
     * Brings the held game back to a saved state ({@link SimulationState#restore()}). The game stays held and the client time does not change. In a
     * network game every participant must restore the state of the same tick while its game is held at the same tick.
     *
     * @param state the state ({@link #saveState()})
     * @throws IllegalStateException if the state is not {@link State#HELD}, or the saved state was closed, belongs to another game or cannot be
     *                               restored any more; the game is unchanged then
     */
    public void restoreState(@NotNull SimulationState state) {
        PacedGame shown = this.requireHeldGame();

        if (state.getSimulation() != shown.getSession().getSimulation()) {
            throw Exceptions.newIllegalStateException("The saved state belongs to another game.");
        }

        state.restore();
    }

    private @NotNull PacedGame requireHeldGame() {
        PacedGame shown = this.game;

        if (this.isEnded()) {
            throw Exceptions.newIllegalStateException("The game ended.");
        }

        if (shown == null) {
            throw Exceptions.newIllegalStateException("No game is shown.");
        }

        if (this.getState() != State.HELD) {
            throw Exceptions.newIllegalStateException("The game is not held.");
        }

        return shown;
    }

    /**
     * Runs ticks of the held game from the next frame on until the advance stops ({@link SimulationAdvance#findStop}); the game stays held
     * between and after the ticks. In {@link State#LOADING} the advance is pending until the next game is shown. In {@link State#ENDED} it stops
     * immediately with {@link SimulationAdvance.Stop#ENDED} and runs no tick. In every case {@link #endFrame} marks the advance as done.
     *
     * @param advance the advance, not used before
     * @throws IllegalStateException if another advance is not done yet, the advance was used before, or the shown or next game is not held
     */
    public void advance(@NotNull SimulationAdvance advance) {
        if (this.advance != null) {
            throw Exceptions.newIllegalStateException("Another advance is not done yet.");
        }

        if (this.getState() == State.RUNNING || !this.holding) {
            throw Exceptions.newIllegalStateException("The game is not held.");
        }

        advance.markUsed();

        this.advance = advance;

        if (this.isEnded()) {
            advance.stop(SimulationAdvance.Stop.ENDED);
        }
    }


    /**
     * Begins a frame. Must be the first call of the frame. An advance whose time limit elapsed stops here, unless only a part of the length of its
     * next tick was added; that tick still runs. If the advance does not stop, the length of the next tick, or the next part of it, is added to the
     * client time, and the pacer is granted the tick once its full length was added. No time is added and no tick is granted while no game is
     * shown, before the first update of the pacer and during a seek of a replay.
     *
     * @param hostTime the host time of the frame in milliseconds, not less than that of the previous frame
     * @return the client time of the frame in milliseconds, as {@link #getTime} returns it
     */
    public long beginFrame(long hostTime) {
        PacedGame shown = this.game;
        SimulationAdvance running = this.findRunningAdvance();

        if (!this.tickDelayed || this.isDelayDrawDue()) {
            this.delayDrawHostTime = hostTime + DELAY_DRAW_INTERVAL_MILLIS;
        }

        this.drawSkippable = false;
        this.tickDelayed   = false;

        this.clock.setHostTime(hostTime);
        this.step.beginFrame();

        if (running != null && !this.step.isTimeOwed() && running.isTimeUp(hostTime)) {
            this.stopAdvance(SimulationAdvance.Stop.TIME_LIMIT);
        } else if (running != null && shown != null && shown.isPacerUpdated() && !shown.isSeeking()) {
            this.step.advance(shown, this.clock, this.maximumFrameMicroseconds);
        }

        this.updateTickTimeLimit();

        return this.getTime(hostTime);
    }

    /**
     * Ends the update of the frame. Must be called after {@link GameStage#endUpdate} and before the drawing. Counts the granted tick if it ran. If
     * the game did not end, evaluates the condition of the advance and stops the advance if a stop reason applies.
     */
    public void endUpdate() {
        PacedGame shown = this.game;

        if (shown == null) {
            return;
        }

        this.drawSkippable = shown.isPacerUpdated();

        shown.checkPacerUpdate();

        this.countTick(shown);

        boolean blocked = this.step.isBlocked(shown);
        SimulationAdvance running = this.findRunningAdvance();

        shown.getPacer().revokeTick();

        if (running == null) {
            return;
        }

        if (this.step.isRun()) {
            running.checkTick();
        } else if (blocked && shown.isNetwork()) {
            this.tickDelayed = true;
        } else if (blocked) {
            this.stopAdvance(SimulationAdvance.Stop.BLOCKED);
        }
    }

    /**
     * Ends the frame. Must be the last call of the frame, also if the drawing was skipped. Marks a stopped advance as done
     * ({@link SimulationAdvance#isDone}); after that {@link #advance} accepts the next one.
     */
    public void endFrame() {
        SimulationAdvance current = this.advance;

        if (current != null && current.findStop() != null) {
            current.finish();

            this.advance = null;
        }
    }


    /**
     * Starts the control of a shown game.
     */
    private void startGame(@NotNull PacedGame shown) {
        this.game = shown;

        this.updateTickTimeLimit();

        if (!this.holding) {
            this.clock.release();

            return;
        }

        this.clock.holdAtNextStart();

        shown.getPacer().setHeld(true);
    }

    /**
     * Replaces the session and the pacer of the game. The new pacer is held if the previous one was; a tick that was granted to the previous pacer
     * and did not run is granted again in the next frame.
     */
    private void replaceSession(@NotNull GameSession session, @NotNull SimulationPacer pacer) {
        PacedGame shown = this.game;

        if (shown == null) {
            return;
        }

        SimulationPacer previous = shown.getPacer();

        this.countTick(shown);

        shown.setSession(session);

        if (previous != pacer) {
            if (previous.isHeld()) {
                previous.setHeld(false);
                pacer.setHeld(true);
            }

            shown.setPacer(pacer);

            this.step.dropGrant();
        }
    }

    /**
     * Stops the advance at the end of a game and holds the game and the client time if the game is shown.
     */
    private void stopGame() {
        PacedGame shown = this.game;

        this.holding = true;

        if (shown != null) {
            this.countTick(shown);
        }

        this.stopAdvance(SimulationAdvance.Stop.ENDED);

        if (shown != null) {
            this.clock.hold();
            shown.getPacer().setHeld(true);
        }
    }

    /**
     * Ends the control of a game that was left. The end of the game can be reported after this call ({@link GameStage#beginOpening}), so the advance
     * is stopped here too.
     */
    private void removeGame() {
        PacedGame left = this.game;

        this.stopGame();

        this.step.dropGrant();

        this.game = null;

        this.updateTickTimeLimit();

        if (left != null) {
            left.getPacer().setHeld(false);
        }

        this.clock.release();
    }

    /**
     * Sets the time limit of the ticks that run until the next call.
     */
    private void updateTickTimeLimit() {
        SimulationAdvance running = this.findRunningAdvance();

        if (this.game == null) {
            this.tickTimeLimit = SimulationAdvance.NO_TIME_LIMIT;
        } else {
            this.tickTimeLimit = running != null ? running.getTickTimeLimit() : SimulationAdvance.DEFAULT_TICK_TIME_LIMIT;
        }
    }

    /**
     * Counts the granted tick for the advance if the pacer was updated and the game ran the tick. Counts at most one tick per frame.
     */
    private void countTick(@NotNull PacedGame shown) {
        SimulationAdvance current = this.advance;

        if (current != null && this.step.countRun(shown)) {
            current.countTick();
        }
    }

    /**
     * Stops the advance if it runs, revokes a granted tick for which no update was called, and discards the remaining client time of the tick.
     */
    private void stopAdvance(SimulationAdvance.@NotNull Stop reason) {
        SimulationAdvance running = this.findRunningAdvance();

        if (running != null) {
            PacedGame shown = this.game;

            running.stop(reason);

            this.step.cancel(shown != null ? shown.getPacer() : null);
        }
    }
}
