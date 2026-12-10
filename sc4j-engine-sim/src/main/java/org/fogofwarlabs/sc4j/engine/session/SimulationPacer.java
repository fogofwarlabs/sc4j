package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.game.TickRate;
import org.fogofwarlabs.sc4j.engine.game.tick.GameClock;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/**
 * Paces the ticks of a game in real time. From the time elapsed between two updates, the current {@link TickRate} and a speed multiplier it
 * runs the due ticks, at most the most ticks per update times the speed. The elapsed time that no tick used yet is the owed time, in
 * microseconds; a tick that could not run uses none. A tick uses its share of the tick rate's period in whole microseconds
 * ({@link TickRate#toMicroseconds(long)}), so the ticks of one period use the period exactly.
 * <p>
 * The {@link OwedTimePolicy} ({@link #setOwedTimePolicy}) limits the owed time; a paused pacer runs no tick and gathers no time. A pacer that
 * follows a game clock ({@link #setGameClock}) takes the clock's tick rate at the start of every update and after every tick; otherwise the
 * client sets the tick rate ({@link #setTickRate}). An unpaced pacer ({@link #setUnpaced}) runs ticks regardless of the time, still bound by
 * the most ticks per update. {@link #increaseSpeed} and {@link #decreaseSpeed} step through the speed steps ({@link #setSpeedSteps}).
 * <p>
 * The pacer is not thread-safe.
 */
public final class SimulationPacer {
    /**
     * The speed multiplier of normal speed: one tick per tick duration.
     */
    public static final int NORMAL_SPEED = 1;
    /**
     * The most ticks one update runs at normal speed by default; at a higher speed the most is that many times the speed.
     */
    public static final int DEFAULT_MAXIMUM_TICKS_PER_UPDATE = 64;
    /**
     * The speed multipliers a pacer steps through by default.
     */
    public static final @NotNull List<@NotNull Integer> DEFAULT_SPEED_STEPS = List.of(1, 2, 4, 8, 16);

    private static void requireMaximumTicksPerUpdate(int maximumTicksPerUpdate) {
        if (maximumTicksPerUpdate < 1) {
            throw Exceptions.newIllegalArgumentException("Invalid most ticks per update: {0}", maximumTicksPerUpdate);
        }
    }


    private int maximumTicksPerUpdate;
    private @NotNull OwedTimePolicy owedTimePolicy;
    private @NotNull List<@NotNull Integer> speedSteps;

    private @Nullable GameClock gameClock;
    private @NotNull TickRate tickRate;
    private int speed;

    private boolean paused;
    private boolean unpaced;

    private long owedMicroseconds;
    private int periodTick;

    /**
     * Creates a {@link SimulationPacer} instance at normal speed with {@value #DEFAULT_MAXIMUM_TICKS_PER_UPDATE} ticks per update at most and
     * the default {@link OwedTimePolicy#ONE_TICK}.
     *
     * @param tickRate the tick duration at the start
     */
    public SimulationPacer(@NotNull TickRate tickRate) {
        this(tickRate, DEFAULT_MAXIMUM_TICKS_PER_UPDATE);
    }

    /**
     * Creates a {@link SimulationPacer} instance at normal speed with the default {@link OwedTimePolicy#ONE_TICK}.
     *
     * @param tickRate              the tick duration at the start
     * @param maximumTicksPerUpdate the most ticks one update runs at normal speed, at least {@code 1}
     * @throws IllegalArgumentException if the most ticks are below {@code 1}
     */
    public SimulationPacer(@NotNull TickRate tickRate, int maximumTicksPerUpdate) {
        requireMaximumTicksPerUpdate(maximumTicksPerUpdate);

        this.maximumTicksPerUpdate = maximumTicksPerUpdate;
        this.owedTimePolicy        = OwedTimePolicy.ONE_TICK;
        this.speedSteps            = DEFAULT_SPEED_STEPS;

        this.gameClock = null;
        this.tickRate  = tickRate;
        this.speed     = NORMAL_SPEED;

        this.paused  = false;
        this.unpaced = false;

        this.owedMicroseconds = 0L;
        this.periodTick       = 0;
    }

    /**
     * @return the most ticks one update runs at normal speed; at a higher speed the most is that many times the speed
     */
    public int getMaximumTicksPerUpdate() {
        return this.maximumTicksPerUpdate;
    }

    /**
     * Sets the most ticks one update runs at normal speed; at a higher speed the most is that many times the speed.
     *
     * @param maximumTicksPerUpdate the most ticks, at least {@code 1}
     * @throws IllegalArgumentException if the most ticks are below {@code 1}
     */
    public void setMaximumTicksPerUpdate(int maximumTicksPerUpdate) {
        requireMaximumTicksPerUpdate(maximumTicksPerUpdate);

        this.maximumTicksPerUpdate = maximumTicksPerUpdate;
    }

    /**
     * @return the policy that says how much owed time stays across updates
     */
    public @NotNull OwedTimePolicy getOwedTimePolicy() {
        return this.owedTimePolicy;
    }

    /**
     * Sets the policy that says how much owed time stays across updates. The current owed time is kept.
     *
     * @param owedTimePolicy the policy
     */
    public void setOwedTimePolicy(@NotNull OwedTimePolicy owedTimePolicy) {
        this.owedTimePolicy = owedTimePolicy;
    }

    /**
     * @return the clock of the game whose tick rate the pacer follows, or {@code null} if the pacer keeps the set tick rate
     */
    public @Nullable GameClock getGameClock() {
        return this.gameClock;
    }

    /**
     * Sets the clock of the game whose tick rate the pacer follows. The pacer takes the clock's tick rate at once and at the start of every
     * update as {@link #setTickRate} does, and after every tick that ran within an update.
     *
     * @param gameClock the clock of the game the pacer runs, or {@code null} to keep the current tick rate
     */
    public void setGameClock(@Nullable GameClock gameClock) {
        this.gameClock = gameClock;

        if (gameClock != null) {
            this.setTickRate(gameClock.getTickRate());
        }
    }

    /**
     * @return the current tick duration the pacer runs the ticks at
     */
    public @NotNull TickRate getTickRate() {
        return this.tickRate;
    }

    /**
     * Sets the current tick duration and limits the owed time by the policy as after an update ({@link OwedTimePolicy#limitAfterTicks}).
     * Another tick rate starts its period with the next tick.
     *
     * @param tickRate the tick duration
     */
    public void setTickRate(@NotNull TickRate tickRate) {
        this.changeTickRate(tickRate);

        this.owedMicroseconds = this.owedTimePolicy.limitAfterTicks(this.owedMicroseconds, this.getTickMicroseconds(), false);
    }

    /**
     * @return the speed multiplier: how many ticks run in the time of one tick duration
     */
    public int getSpeed() {
        return this.speed;
    }

    /**
     * Sets the speed multiplier.
     *
     * @param speed how many ticks run in the time of one tick duration, at least {@value #NORMAL_SPEED}
     * @throws IllegalArgumentException if the speed is below {@value #NORMAL_SPEED}
     */
    public void setSpeed(int speed) {
        if (speed < NORMAL_SPEED) {
            throw Exceptions.newIllegalArgumentException("Invalid speed: {0}", speed);
        }

        this.speed = speed;
    }

    /**
     * @return the speed multipliers {@link #increaseSpeed} and {@link #decreaseSpeed} step through, ascending
     */
    public @NotNull List<@NotNull Integer> getSpeedSteps() {
        return this.speedSteps;
    }

    /**
     * Sets the speed multipliers {@link #increaseSpeed} and {@link #decreaseSpeed} step through; the current speed stays.
     *
     * @param speedSteps the multipliers, strictly ascending from at least {@value #NORMAL_SPEED}, copied
     * @throws IllegalArgumentException if the list is empty, not strictly ascending or has a multiplier below {@value #NORMAL_SPEED}
     */
    public void setSpeedSteps(@NotNull List<@NotNull Integer> speedSteps) {
        int previous = NORMAL_SPEED - 1;

        if (speedSteps.isEmpty()) {
            throw Exceptions.newIllegalArgumentException("The speed steps are empty.");
        }

        for (int step : speedSteps) {
            if (step <= previous) {
                throw Exceptions.newIllegalArgumentException("Invalid speed steps: {0}", speedSteps);
            }

            previous = step;
        }

        this.speedSteps = List.copyOf(speedSteps);
    }

    /**
     * Sets the speed to the first speed step above the current speed; at or above the last step the speed stays.
     */
    public void increaseSpeed() {
        for (int step : this.speedSteps) {
            if (step > this.speed) {
                this.speed = step;

                return;
            }
        }
    }

    /**
     * Sets the speed to the last speed step below the current speed; at or below the first step the speed stays.
     */
    public void decreaseSpeed() {
        for (int index = this.speedSteps.size() - 1; index >= 0; index--) {
            int step = this.speedSteps.get(index);

            if (step < this.speed) {
                this.speed = step;

                return;
            }
        }
    }

    /**
     * @return {@code true} if the pacer is paused, {@code false} otherwise
     */
    public boolean isPaused() {
        return this.paused;
    }

    /**
     * Sets whether the pacer is paused.
     *
     * @param paused whether the pacer pauses
     */
    public void setPaused(boolean paused) {
        this.paused = paused;
    }

    /**
     * @return {@code true} if the pacer runs ticks regardless of the elapsed time, {@code false} if it paces them
     */
    public boolean isUnpaced() {
        return this.unpaced;
    }

    /**
     * Sets whether the pacer runs ticks regardless of the elapsed time: an unpaced update runs ticks until one cannot run or the update ran its
     * most ticks, and gathers no owed time. Resets the owed time.
     *
     * @param unpaced whether the pacer runs ticks regardless of the elapsed time
     */
    public void setUnpaced(boolean unpaced) {
        this.unpaced          = unpaced;
        this.owedMicroseconds = 0L;
    }

    /**
     * @return the elapsed time that no tick used yet, in microseconds
     */
    public long getOwedMicroseconds() {
        return this.owedMicroseconds;
    }

    /**
     * Returns the time the next tick uses, its share of the current tick rate's period, in whole microseconds.
     */
    private long getTickMicroseconds() {
        return this.tickRate.toMicroseconds(this.periodTick + 1L) - this.tickRate.toMicroseconds(this.periodTick);
    }


    /**
     * Runs the ticks due after some time elapsed. The time times the speed is added to the owed time and limited by the policy
     * ({@link OwedTimePolicy#limitBeforeTicks}); while the next tick's time is owed, a tick runs and uses it, at most the most ticks per update
     * times the speed. A tick that does not run stops the update. The policy then limits the owed time left
     * ({@link OwedTimePolicy#limitAfterTicks}). An unpaced pacer runs ticks until one does not run or the update ran its most ticks.
     * <p>
     * A pacer that follows a game clock first takes a changed tick rate as {@link #setTickRate} does, and after each tick takes the clock's tick
     * rate without limiting the owed time.
     *
     * @param elapsedMilliseconds the time since the last update in milliseconds, a negative time counts as none
     * @param tick                runs one tick: {@code true} if it ran, {@code false} if it could not run and the update stops
     * @return the ticks that ran
     */
    public int update(long elapsedMilliseconds, @NotNull BooleanSupplier tick) {
        GameClock followed = this.gameClock;

        if (followed != null && !followed.getTickRate().equals(this.tickRate)) {
            this.setTickRate(followed.getTickRate());
        }

        if (this.paused) {
            return 0;
        }

        int limit = (int) Math.min((long) this.maximumTicksPerUpdate * this.speed, Integer.MAX_VALUE);
        int ran = 0;

        if (this.unpaced) {
            while (ran < limit && tick.getAsBoolean()) {
                ran++;
            }

            return ran;
        }

        long tickMicroseconds = this.getTickMicroseconds();
        boolean stopped = false;

        this.owedMicroseconds += TimeUnit.MILLISECONDS.toMicros(Math.max(0L, elapsedMilliseconds)) * this.speed;
        this.owedMicroseconds = this.owedTimePolicy.limitBeforeTicks(this.owedMicroseconds, tickMicroseconds);

        while (ran < limit && this.owedMicroseconds >= tickMicroseconds) {
            if (!tick.getAsBoolean()) {
                stopped = true;

                break;
            }

            this.owedMicroseconds -= tickMicroseconds;
            this.periodTick = (this.periodTick + 1) % this.tickRate.getPeriodTicks();
            ran++;

            if (followed != null) {
                this.changeTickRate(followed.getTickRate());
            }

            tickMicroseconds = this.getTickMicroseconds();
        }

        this.owedMicroseconds = this.owedTimePolicy.limitAfterTicks(this.owedMicroseconds, tickMicroseconds, stopped);

        return ran;
    }

    /**
     * Drops the owed time: the next update counts only its own elapsed time.
     */
    public void reset() {
        this.owedMicroseconds = 0L;
    }

    /**
     * Takes another tick rate without limiting the owed time: its period starts with the next tick.
     */
    private void changeTickRate(@NotNull TickRate changed) {
        if (!changed.equals(this.tickRate)) {
            this.tickRate   = changed;
            this.periodTick = 0;
        }
    }
}
