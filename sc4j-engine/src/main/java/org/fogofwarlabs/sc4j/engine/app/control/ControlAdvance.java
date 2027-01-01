package org.fogofwarlabs.sc4j.engine.app.control;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.script.ScriptException;
import org.fogofwarlabs.sc4j.engine.script.console.ScriptConsoleCondition;
import org.fogofwarlabs.sc4j.engine.session.SimulationAdvance;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

/**
 * Advances the held game and answers with the number of ticks that ran and the reason the advance stopped.
 */
final class ControlAdvance extends ControlOperation {
    private final @NotNull ControlledGame game;

    private final @NotNull SimulationAdvance advance;
    private final @Nullable ScriptConsoleCondition condition;

    private @Nullable ScriptException conditionFailure;

    /**
     * Creates a {@link ControlAdvance} instance that is not started.
     *
     * @param game          the game operations
     * @param reply         the reply that receives the result
     * @param ticks         the maximum number of ticks, at least {@code 1}
     * @param condition     the condition that stops the advance, closed when the advance ends, or {@code null} for none
     * @param timeLimit     the maximum host time in milliseconds, rounded up to a whole number, or {@link SimulationAdvance#NO_TIME_LIMIT}
     * @param tickTimeLimit the maximum host time of one tick, as {@code timeLimit}
     */
    ControlAdvance(@NotNull ControlledGame game, @NotNull ControlReply reply,
                   int ticks, @Nullable ScriptConsoleCondition condition, double timeLimit, double tickTimeLimit) {
        super(reply);

        this.game = game;

        this.advance   = new SimulationAdvance.Builder(ticks).setUntil(condition != null ? () -> this.testCondition(condition) : null)
                                                             .setTimeLimit((long) Math.ceil(timeLimit))
                                                             .setTickTimeLimit((long) Math.ceil(tickTimeLimit))
                                                             .build();
        this.condition = condition;

        this.conditionFailure = null;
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
     */
    @Override
    void start() {
        try {
            this.game.getSimulationControl().advance(this.advance);
        } catch (IllegalStateException exception) {
            this.closeCondition();
            this.fail(String.valueOf(exception.getMessage()));
        }
    }

    /**
     * Cancels the operation before its start.
     */
    @Override
    void cancel() {
        this.answer(SimulationAdvance.Stop.CANCELLED);
    }

    /**
     * Aborts the operation after its connection closed or its start failed with an exception.
     * <p>
     * Stops the advance and holds the game.
     */
    @Override
    void abort() {
        if (this.advance.findStop() == null) {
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
        SimulationAdvance.Stop stop = this.advance.findStop();

        if (stop != null && this.advance.isDone()) {
            this.answer(stop);
        }
    }

    private boolean testCondition(@NotNull ScriptConsoleCondition condition) {
        try {
            return condition.test();
        } catch (ScriptException exception) {
            this.conditionFailure = exception;

            throw Exceptions.newIllegalStateException(exception, "The condition failed: {0}", exception.getMessage());
        }
    }

    private void answer(SimulationAdvance.@NotNull Stop stop) {
        Map<String, Object> result = this.game.describeAdvance(this.advance, stop);
        RuntimeException failure = this.advance.findFailure();
        ScriptException thrown = this.conditionFailure;

        this.closeCondition();

        if (thrown != null) {
            this.finish();
            this.getReply().failCondition(thrown, result);
        } else if (failure != null) {
            this.fail(String.valueOf(failure.getMessage()));
        } else {
            this.succeed(result);
        }
    }

    private void closeCondition() {
        if (this.condition != null) {
            this.condition.close();
        }
    }
}
