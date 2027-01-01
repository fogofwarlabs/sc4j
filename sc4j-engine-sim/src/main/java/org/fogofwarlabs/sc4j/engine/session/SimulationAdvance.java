package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.function.BooleanSupplier;

/**
 * Describes one request to a {@link SimulationControl} to run ticks of the held game ({@link SimulationControl#advance}) and stores its result.
 * An instance can be used once.
 * <p>
 * The stop reason ({@link #findStop}) is set once. The advance is done ({@link #isDone}) after the next {@link SimulationControl#endFrame} call
 * that follows the stop; the result does not change after that.
 */
public final class SimulationAdvance {
    /**
     * The value of {@link Builder#setTimeLimit} and {@link Builder#setTickTimeLimit} for no time limit.
     */
    public static final long NO_TIME_LIMIT = 0L;
    /**
     * The time limit in milliseconds of a tick of an advance without another one ({@link Builder#setTickTimeLimit}), and of a tick that runs
     * without an advance.
     */
    public static final long DEFAULT_TICK_TIME_LIMIT = 10_000L;

    private static final long NO_HOST_TIME = -1L;

    /**
     * Names why an advance stopped. If several reasons apply after a tick, the first of {@link #ENDED}, {@link #ERROR}, {@link #UNTIL} and
     * {@link #TICKS} is set.
     */
    public enum Stop {
        /**
         * The requested number of ticks ran.
         */
        TICKS,
        /**
         * The condition was {@code true} after a tick ({@link Builder#setUntil}).
         */
        UNTIL,
        /**
         * The game ended ({@link GameStage#findEnd}).
         */
        ENDED,
        /**
         * The time limit elapsed ({@link Builder#setTimeLimit}).
         */
        TIME_LIMIT,
        /**
         * The condition threw an exception ({@link #findFailure}).
         */
        ERROR,
        /**
         * A granted tick did not run, for example because the pacer is paused. A tick of a network game is waited for instead.
         */
        BLOCKED,
        /**
         * The advance was cancelled by {@link SimulationControl#hold} or {@link SimulationControl#resume}.
         */
        CANCELLED
    }

    /**
     * Builds {@link SimulationAdvance} instances.
     */
    public static final class Builder {
        private final int ticks;
        private @Nullable BooleanSupplier until;
        private long timeLimit;
        private long tickTimeLimit;

        /**
         * Creates a {@link Builder} instance without condition and without time limit, whose ticks have the limit
         * {@link #DEFAULT_TICK_TIME_LIMIT}.
         *
         * @param ticks the maximum number of ticks the advance runs, at least {@code 1}
         * @throws IllegalArgumentException if the ticks are below {@code 1}
         */
        public Builder(int ticks) {
            if (ticks < 1) {
                throw Exceptions.newIllegalArgumentException("Invalid ticks of an advance: {0}", ticks);
            }

            this.ticks         = ticks;
            this.until         = null;
            this.timeLimit     = NO_TIME_LIMIT;
            this.tickTimeLimit = DEFAULT_TICK_TIME_LIMIT;
        }

        /**
         * Sets the condition that stops the advance. It is evaluated in {@link SimulationControl#endUpdate} after each tick of the advance, except
         * a tick that ended the game. It is not evaluated before the first tick.
         *
         * @param until the condition, {@code true} to stop, or {@code null} for none
         * @return this instance for chaining
         */
        public @NotNull Builder setUntil(@Nullable BooleanSupplier until) {
            this.until = until;

            return this;
        }

        /**
         * Sets the maximum host time of the advance. The time is measured from the first {@link SimulationControl#beginFrame} after the request and
         * includes frames without a shown game. It is checked only between two ticks.
         *
         * @param millis the time in milliseconds, or {@link #NO_TIME_LIMIT}
         * @return this instance for chaining
         * @throws IllegalArgumentException if the time is negative
         */
        public @NotNull Builder setTimeLimit(long millis) {
            if (millis < 0L) {
                throw Exceptions.newIllegalArgumentException("Invalid time limit of an advance: {0}", millis);
            }

            this.timeLimit = millis;

            return this;
        }

        /**
         * Sets the maximum host time of one tick of the advance ({@link SimulationControl#getTickTimeLimit()}). A {@link TickWatch} enforces the
         * limit; the control only stores it.
         *
         * @param millis the time in milliseconds, or {@link #NO_TIME_LIMIT}
         * @return this instance for chaining
         * @throws IllegalArgumentException if the time is negative
         */
        public @NotNull Builder setTickTimeLimit(long millis) {
            if (millis < 0L) {
                throw Exceptions.newIllegalArgumentException("Invalid time limit of a tick: {0}", millis);
            }

            this.tickTimeLimit = millis;

            return this;
        }

        /**
         * Builds a {@link SimulationAdvance} instance for one request.
         *
         * @return the created {@link SimulationAdvance} instance
         */
        public @NotNull SimulationAdvance build() {
            return new SimulationAdvance(this);
        }
    }


    private final int ticks;
    private final @Nullable BooleanSupplier until;
    private final long timeLimit;
    private final long tickTimeLimit;

    private boolean used;
    private long startHostTime;

    private int ticksRun;
    private @Nullable Stop stop;
    private @Nullable RuntimeException failure;
    private boolean done;

    private SimulationAdvance(@NotNull Builder builder) {
        this.ticks         = builder.ticks;
        this.until         = builder.until;
        this.timeLimit     = builder.timeLimit;
        this.tickTimeLimit = builder.tickTimeLimit;

        this.used          = false;
        this.startHostTime = NO_HOST_TIME;

        this.ticksRun = 0;
        this.stop     = null;
        this.failure  = null;
        this.done     = false;
    }

    /**
     * @return the maximum number of ticks the advance runs
     */
    public int getTicks() {
        return this.ticks;
    }

    /**
     * @return the maximum host time of the advance in milliseconds, or {@link #NO_TIME_LIMIT}
     */
    public long getTimeLimit() {
        return this.timeLimit;
    }

    /**
     * @return the maximum host time of one tick of the advance in milliseconds, or {@link #NO_TIME_LIMIT}
     */
    public long getTickTimeLimit() {
        return this.tickTimeLimit;
    }

    /**
     * @return the ticks of the game the advance ran so far; ticks a replay runs on a seek do not count
     */
    public int getTicksRun() {
        return this.ticksRun;
    }

    /**
     * @return why the advance stopped, or {@code null} while it is pending or runs
     */
    public @Nullable Stop findStop() {
        return this.stop;
    }

    /**
     * @return the exception of the condition if the advance stopped with {@link Stop#ERROR}, {@code null} otherwise
     */
    public @Nullable RuntimeException findFailure() {
        return this.failure;
    }

    /**
     * @return {@code true} if the advance stopped and {@link SimulationControl#endFrame} was called after it, {@code false} otherwise
     */
    public boolean isDone() {
        return this.done;
    }


    /**
     * Marks the advance as used.
     *
     * @throws IllegalStateException if the advance was used before
     */
    void markUsed() {
        if (this.used) {
            throw Exceptions.newIllegalStateException("The advance was already used.");
        }

        this.used = true;
    }

    /**
     * Tests whether the time limit elapsed. The first call sets the start time.
     *
     * @param hostTime the host time of the frame in milliseconds
     * @return {@code true} if the advance has a time limit and it elapsed, {@code false} otherwise
     */
    boolean isTimeUp(long hostTime) {
        if (this.startHostTime == NO_HOST_TIME) {
            this.startHostTime = hostTime;
        }

        return this.timeLimit != NO_TIME_LIMIT && hostTime - this.startHostTime >= this.timeLimit;
    }

    /**
     * Counts one tick the advance ran.
     */
    void countTick() {
        this.ticksRun++;
    }

    /**
     * Sets the stop reason after a tick: evaluates the condition, then compares the number of ticks that ran with the requested number. The reason
     * stays unset if the advance continues.
     */
    void checkTick() {
        BooleanSupplier condition = this.until;

        try {
            if (condition != null && condition.getAsBoolean()) {
                this.stop = Stop.UNTIL;

                return;
            }
        } catch (RuntimeException exception) {
            this.failure = exception;
            this.stop    = Stop.ERROR;

            return;
        }

        if (this.ticksRun >= this.ticks) {
            this.stop = Stop.TICKS;
        }
    }

    /**
     * Stops the advance.
     *
     * @param reason why the advance stops
     */
    void stop(@NotNull Stop reason) {
        this.stop = reason;
    }

    /**
     * Marks the stopped advance as done.
     */
    void finish() {
        this.done = true;
    }
}
