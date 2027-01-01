package org.fogofwarlabs.sc4j.engine.app.control;

import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.engine.session.SimulationAdvance;
import org.fogofwarlabs.sc4j.engine.session.SimulationControl;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

/**
 * Presses a key or a button, advances the held game by a number of ticks, or counts the same number of client frames if no game is held, and then
 * releases the key or button. If the advance stops earlier, for example at the end of the game, the key or button is released at that point. The
 * result is that of the advance ({@link ControlledGame#describeAdvance}), empty if no game is held.
 */
final class ControlPress extends ControlOperation {
    private static final @NotNull String CANCELLED_MESSAGE = "The press was cancelled.";

    private final @NotNull ControlledGame game;

    private final int ticks;
    private final @NotNull Runnable press;
    private final @NotNull Runnable release;

    private @Nullable SimulationAdvance advance;
    private int frames;

    /**
     * Creates a {@link ControlPress} instance that is not started.
     *
     * @param game    the game operations
     * @param reply   the reply that receives the result
     * @param ticks   the ticks or frames between the press and the release, at least {@code 1}
     * @param press   presses the key or button
     * @param release releases the key or button
     */
    ControlPress(@NotNull ControlledGame game, @NotNull ControlReply reply, int ticks, @NotNull Runnable press, @NotNull Runnable release) {
        super(reply);

        this.game = game;

        this.ticks   = ticks;
        this.press   = press;
        this.release = release;

        this.advance = null;
        this.frames  = 0;
    }

    /**
     * Returns whether the operation can advance the game. Such an operation does not start while a stopped advance is not done yet.
     *
     * @return {@code true} if the operation can advance the game, {@code false} otherwise
     */
    @Override
    boolean isAdvancing() {
        return true;
    }


    /**
     * Starts the operation. Called on the client thread while no script code runs.
     * <p>
     * Releases the key or button if the press fails with an exception.
     */
    @Override
    void start() {
        SimulationControl simulation = this.game.getSimulationControl();

        if (simulation.getState() == SimulationControl.State.HELD || simulation.findAdvance() != null) {
            SimulationAdvance started = new SimulationAdvance.Builder(this.ticks).build();

            try {
                simulation.advance(started);
            } catch (IllegalStateException exception) {
                this.fail(String.valueOf(exception.getMessage()));

                return;
            }

            this.advance = started;
        }

        try {
            this.press.run();
        } catch (RuntimeException exception) {
            IgnoreException.execute(this.release::run);

            throw exception;
        }
    }

    /**
     * Cancels the operation before its start.
     */
    @Override
    void cancel() {
        this.fail(CANCELLED_MESSAGE);
    }

    /**
     * Aborts the operation after its connection closed or its start failed with an exception.
     * <p>
     * Stops the advance and holds the game.
     */
    @Override
    void abort() {
        SimulationAdvance current = this.advance;

        if (current != null && current.findStop() == null) {
            this.game.getSimulationControl().hold();
        }
    }

    /**
     * Continues the started operation at the end of a frame.
     *
     * @param drawn {@code true} if the frame was drawn, {@code false} otherwise
     */
    @Override
    void endFrame(boolean drawn) {
        SimulationAdvance current = this.advance;

        this.frames++;

        if (current == null) {
            if (this.frames >= this.ticks) {
                this.release.run();
                this.succeed(Map.of());
            }

            return;
        }

        SimulationAdvance.Stop stop = current.findStop();

        if (stop == null || !current.isDone()) {
            return;
        }

        this.release.run();

        if (stop == SimulationAdvance.Stop.CANCELLED) {
            this.fail(CANCELLED_MESSAGE);
        } else {
            this.succeed(this.game.describeAdvance(current, stop));
        }
    }
}
