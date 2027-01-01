package org.fogofwarlabs.sc4j.engine.game.tick;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.Serial;

/**
 * Thrown by a loop of the game when the end of the running tick was requested ({@link TickRunner#isStopRequested()}). The tick fails, and the
 * game keeps the state in which the loop stopped. A game can extend the class with the values that describe the loop.
 */
public class StalledTickException extends IllegalStateException {
    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * Creates a {@link StalledTickException} instance for the running tick with the standard message.
     *
     * @param runner the runner of the tick, whose end was requested
     * @return the created {@link StalledTickException} instance
     */
    public static @NotNull StalledTickException create(@NotNull TickRunner runner) {
        return new StalledTickException(runner, Exceptions.format("Tick {0} did not end within its time limit.", runner.getRunningTick()));
    }

    /**
     * Finds the first {@link StalledTickException} in an exception and its causes.
     *
     * @param failure the exception
     * @return the exception found, or {@code null} if there is none
     */
    public static @Nullable StalledTickException find(@NotNull Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof StalledTickException stalled) {
                return stalled;
            }
        }

        return null;
    }


    private final int tick;
    private final long timeLimit;

    /**
     * Creates a {@link StalledTickException} instance for the running tick.
     *
     * @param runner  the runner of the tick, whose end was requested
     * @param message the message
     */
    protected StalledTickException(@NotNull TickRunner runner, @NotNull String message) {
        super(message);

        this.tick      = runner.getRunningTick();
        this.timeLimit = runner.getStopTimeLimit();
    }

    /**
     * @return the tick that was stopped
     */
    public int getTick() {
        return this.tick;
    }

    /**
     * @return the time limit that the tick exceeded, in milliseconds ({@link TickRunner#getStopTimeLimit()})
     */
    public long getTimeLimit() {
        return this.timeLimit;
    }
}
