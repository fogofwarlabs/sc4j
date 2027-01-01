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
 * The {@link OwedTimePolicy} ({@link #setOwedTimePolicy}) limits the owed time; a paused pacer runs no tick and adds no owed time. A pacer that
 * follows a game clock ({@link #setGameClock}) applies the clock's tick rate at the start of every update and after every tick; otherwise the
 * client sets the tick rate ({@link #setTickRate}). For a game whose next tick can take no time, the {@link UntimedTicks} of the game report it
 * ({@link #setUntimedTicks}): an update whose next tick is untimed runs a fixed number of ticks regardless of the time. An unpaced pacer
 * ({@link #setUnpaced}) runs ticks regardless of the time, still bound by the most ticks per update. A tick the game holds back uses its time
 * without running ({@link #skipTick}). {@link #increaseSpeed} and {@link #decreaseSpeed} step through the speed steps ({@link #setSpeedSteps}).
 * <p>
 * A held pacer ({@link #setHeld}) runs ticks independently of the elapsed time: each update runs at most the one tick granted before it
 * ({@link #grantTick}).
 * <p>
 * A pacer with a {@link PacerObserver} ({@link #setObserver}) runs each tick through it and ends each update that runs ticks at it, such as a
 * profile that measures the ticks and the delays by a tick that could not run; the observer only measures and never changes which ticks run.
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

    private static int getUpdateLimit(int ticksPerUpdate, int speed) {
        return (int) Math.min((long) ticksPerUpdate * speed, Integer.MAX_VALUE);
    }


    private int maximumTicksPerUpdate;
    private @NotNull OwedTimePolicy owedTimePolicy;
    private @NotNull List<@NotNull Integer> speedSteps;

    private @Nullable GameClock gameClock;
    private @NotNull TickRate tickRate;
    private @Nullable UntimedTicks untimedTicks;
    private int speed;

    private boolean paused;
    private boolean unpaced;

    private boolean held;
    private boolean tickGranted;
    private boolean tickRequested;

    private long owedMicroseconds;
    private int periodTick;

    private @Nullable PacerObserver observer;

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

        this.gameClock    = null;
        this.tickRate     = tickRate;
        this.untimedTicks = null;
        this.speed        = NORMAL_SPEED;

        this.paused  = false;
        this.unpaced = false;

        this.held          = false;
        this.tickGranted   = false;
        this.tickRequested = false;

        this.owedMicroseconds = 0L;
        this.periodTick       = 0;

        this.observer = null;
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
     * @return the policy that limits the owed time kept across updates
     */
    public @NotNull OwedTimePolicy getOwedTimePolicy() {
        return this.owedTimePolicy;
    }

    /**
     * Sets the policy that limits the owed time kept across updates. The current owed time is kept.
     *
     * @param owedTimePolicy the policy
     */
    public void setOwedTimePolicy(@NotNull OwedTimePolicy owedTimePolicy) {
        this.owedTimePolicy = owedTimePolicy;
    }

    /**
     * @return the clock of the game whose tick rate the pacer follows, or {@code null} if the pacer keeps the set tick rate
     */
    public @Nullable GameClock findGameClock() {
        return this.gameClock;
    }

    /**
     * Sets the clock of the game whose tick rate the pacer follows. The pacer applies the clock's tick rate at once and at the start of every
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
     * @return the untimed ticks of the game, or {@code null} if every tick takes the time of the tick rate
     */
    public @Nullable UntimedTicks findUntimedTicks() {
        return this.untimedTicks;
    }

    /**
     * Sets the untimed ticks of the game. An update whose next tick is untimed runs ticks regardless of the elapsed time while the next tick
     * stays untimed, at most the untimed ticks per update times the speed, and drops the owed time; a timed update stops before an
     * untimed tick.
     *
     * @param untimedTicks the untimed ticks, or {@code null} if every tick takes the time of the tick rate
     * @throws IllegalArgumentException if its ticks per update are below {@code 1}
     */
    public void setUntimedTicks(@Nullable UntimedTicks untimedTicks) {
        if (untimedTicks != null) {
            requireMaximumTicksPerUpdate(untimedTicks.getTicksPerUpdate());
        }

        this.untimedTicks = untimedTicks;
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
     * most ticks, and adds no owed time. Resets the owed time.
     *
     * @param unpaced whether the pacer runs ticks regardless of the elapsed time
     */
    public void setUnpaced(boolean unpaced) {
        this.unpaced          = unpaced;
        this.owedMicroseconds = 0L;
    }

    /**
     * @return {@code true} if the pacer is held and each update runs at most the one granted tick, {@code false} otherwise
     */
    public boolean isHeld() {
        return this.held;
    }

    /**
     * Sets whether the pacer is held. An update of a held pacer runs the one tick granted before it ({@link #grantTick}) or none. The elapsed time,
     * the speed, {@link #setUnpaced}, the untimed ticks per update and the most ticks per update have no effect, and no owed time is added.
     * {@link #setPaused} still applies: a held and paused pacer does not run the granted tick.
     * <p>
     * A change resets the owed time and removes a granted tick. If the pacer is held during an update, the update runs no further tick. Does
     * nothing if the value does not change.
     * <p>
     * A held pacer runs no tick without a grant. {@link GameClock#holdTick()} is a separate function: that tick runs without advancing the game
     * time.
     *
     * @param held whether the pacer is held
     */
    public void setHeld(boolean held) {
        if (held == this.held) {
            return;
        }

        this.held             = held;
        this.tickGranted      = false;
        this.tickRequested    = false;
        this.owedMicroseconds = 0L;
    }

    /**
     * @return {@code true} if a tick is granted ({@link #grantTick}) and no update was called since, {@code false} otherwise
     */
    public boolean isTickGranted() {
        return this.tickGranted;
    }

    /**
     * @return {@code true} if the pacer is held and an update was called since the hold began and since the last {@link #grantTick} call, {@code false} otherwise
     */
    public boolean isTickRequested() {
        return this.tickRequested;
    }

    /**
     * Returns the time the next tick uses at normal speed: its share of the period of the tick rate. The tick rate is that of the game clock if one
     * is set ({@link #setGameClock}).
     *
     * @return the time in microseconds, {@code 0} if the next tick is untimed ({@link #setUntimedTicks})
     */
    public long getNextTickMicroseconds() {
        GameClock followed = this.gameClock;
        UntimedTicks untimed = this.untimedTicks;

        if (untimed != null && untimed.isNextTickUntimed()) {
            return 0L;
        }

        if (followed != null && !followed.getTickRate().equals(this.tickRate)) {
            return followed.getTickRate().toMicroseconds(1L);
        }

        return this.getTickMicroseconds();
    }

    /**
     * @return the elapsed time that no tick used yet, in microseconds
     */
    public long getOwedMicroseconds() {
        return this.owedMicroseconds;
    }

    /**
     * @return the observer of the pacer's ticks, or {@code null} if they are not observed
     */
    public @Nullable PacerObserver findObserver() {
        return this.observer;
    }

    /**
     * Sets the observer of the pacer's ticks: each tick of an update runs through it ({@link PacerObserver#runTick}) and each update that runs
     * ticks ends at it ({@link PacerObserver#endUpdate}).
     *
     * @param observer the observer, or {@code null} to stop observing
     */
    public void setObserver(@Nullable PacerObserver observer) {
        this.observer = observer;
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
     * ({@link OwedTimePolicy#limitAfterTicks}). An unpaced pacer runs ticks until one does not run or the update ran its most ticks. While the
     * next tick is untimed ({@link #setUntimedTicks}), the update runs it regardless of the time, at most the untimed ticks per update times
     * the speed, and drops the owed time; a timed update stops before an untimed tick.
     * <p>
     * An update of a held pacer ({@link #setHeld}) runs the granted tick or none, regardless of the elapsed time.
     * <p>
     * A pacer that follows a game clock first applies a changed tick rate as {@link #setTickRate} does, and after each tick applies the clock's
     * tick rate without limiting the owed time.
     *
     * @param elapsedMillis the time since the last update in milliseconds, a negative time counts as none
     * @param tick          runs one tick: {@code true} if it ran, {@code false} if it could not run and the update stops
     * @return the number of ticks that ran
     */
    public int update(long elapsedMillis, @NotNull BooleanSupplier tick) {
        GameClock followed = this.gameClock;
        UntimedTicks untimed = this.untimedTicks;

        if (followed != null && !followed.getTickRate().equals(this.tickRate)) {
            this.setTickRate(followed.getTickRate());
        }

        if (this.held) {
            return this.runHeldTick(tick);
        }

        if (this.paused) {
            return 0;
        }

        int limit = getUpdateLimit(this.maximumTicksPerUpdate, this.speed);
        int ran = 0;

        if (this.unpaced) {
            while (ran < limit && !this.held && this.runTick(tick)) {
                ran++;
            }

            return this.endUpdate(ran, false);
        }

        if (untimed != null && untimed.isNextTickUntimed()) {
            return this.endUpdate(this.runUntimedTicks(untimed, tick), false);
        }

        long tickMicroseconds = this.getTickMicroseconds();
        boolean stopped = false;

        this.owedMicroseconds += TimeUnit.MILLISECONDS.toMicros(Math.max(0L, elapsedMillis)) * this.speed;
        this.owedMicroseconds = this.owedTimePolicy.limitBeforeTicks(this.owedMicroseconds, tickMicroseconds);

        while (ran < limit && this.owedMicroseconds >= tickMicroseconds && (untimed == null || !untimed.isNextTickUntimed())) {
            if (!this.runTick(tick)) {
                stopped = true;

                break;
            }

            this.owedMicroseconds -= tickMicroseconds;
            this.periodTick = (this.periodTick + 1) % this.tickRate.getPeriodTicks();
            ran++;

            if (followed != null) {
                this.changeTickRate(followed.getTickRate());
            }

            if (this.held) {
                this.owedMicroseconds = 0L;

                return this.endUpdate(ran, false);
            }

            tickMicroseconds = this.getTickMicroseconds();
        }

        boolean behind = !stopped && ran == limit && this.owedMicroseconds >= tickMicroseconds;

        this.owedMicroseconds = this.owedTimePolicy.limitAfterTicks(this.owedMicroseconds, tickMicroseconds, stopped);

        return this.endUpdate(ran, behind);
    }

    /**
     * Runs the granted tick of a held pacer and removes the grant, also if the tick does not run. A tick that ran uses its share of the tick
     * rate's period, like a tick of a pacer that is not held.
     *
     * @param tick runs one tick: {@code true} if it ran, {@code false} if it could not run
     * @return the number of ticks that ran, {@code 0} or {@code 1}
     */
    private int runHeldTick(@NotNull BooleanSupplier tick) {
        GameClock followed = this.gameClock;
        UntimedTicks untimed = this.untimedTicks;
        boolean granted = this.tickGranted;

        this.tickGranted   = false;
        this.tickRequested = true;

        if (!granted || this.paused) {
            return 0;
        }

        boolean timed = untimed == null || !untimed.isNextTickUntimed();

        if (!this.runTick(tick)) {
            return this.endUpdate(0, false);
        }

        if (timed) {
            this.periodTick = (this.periodTick + 1) % this.tickRate.getPeriodTicks();
        }

        if (followed != null) {
            this.changeTickRate(followed.getTickRate());
        }

        return this.endUpdate(1, false);
    }

    /**
     * Runs one tick, through the observer if one observes the ticks.
     */
    private boolean runTick(@NotNull BooleanSupplier tick) {
        PacerObserver current = this.observer;

        return current == null ? tick.getAsBoolean() : current.runTick(tick);
    }

    /**
     * Ends an update at the observer if one observes the ticks.
     *
     * @param ran    the number of ticks that ran
     * @param behind whether the update ran its most ticks with a tick's time still owed
     * @return the number of ticks that ran
     */
    private int endUpdate(int ran, boolean behind) {
        PacerObserver current = this.observer;

        if (current != null) {
            current.endUpdate(behind, TimeUnit.MICROSECONDS.toNanos(this.getTickMicroseconds()));
        }

        return ran;
    }

    /**
     * Runs untimed ticks regardless of the time while the next tick stays untimed, at most the untimed ticks per update times the speed, until
     * one does not run; drops the owed time.
     *
     * @param untimed the untimed ticks of the game
     * @param tick    runs one tick: {@code true} if it ran, {@code false} if it could not run and the update stops
     * @return the number of ticks that ran
     */
    private int runUntimedTicks(@NotNull UntimedTicks untimed, @NotNull BooleanSupplier tick) {
        GameClock followed = this.gameClock;
        int limit = getUpdateLimit(untimed.getTicksPerUpdate(), this.speed);
        int ran = 0;

        this.owedMicroseconds = 0L;

        while (ran < limit && !this.held && untimed.isNextTickUntimed() && this.runTick(tick)) {
            ran++;

            if (followed != null) {
                this.changeTickRate(followed.getTickRate());
            }
        }

        return ran;
    }

    /**
     * Grants the held pacer one tick, which its next update runs. Another call before that update has no effect.
     *
     * @throws IllegalStateException if the pacer is not held
     */
    public void grantTick() {
        if (!this.held) {
            throw Exceptions.newIllegalStateException("A tick can be granted only while the pacer is held.");
        }

        this.tickGranted   = true;
        this.tickRequested = false;
    }

    /**
     * Removes the granted tick, so that the next update runs none. Does nothing if no tick is granted.
     */
    public void revokeTick() {
        this.tickGranted = false;
    }

    /**
     * Uses the time of the next tick without running it, as a tick that ran would: the owed time drops by the next tick's time, at least to
     * none, and the tick after it uses the next share of the tick rate's period. A game that holds a tick back while the other participants
     * catch up runs its later ticks one tick duration later. Does nothing while the pacer is held, because a held pacer has no owed time and its
     * next tick is granted again.
     */
    public void skipTick() {
        if (this.held) {
            return;
        }

        this.owedMicroseconds = Math.max(0L, this.owedMicroseconds - this.getTickMicroseconds());
        this.periodTick       = (this.periodTick + 1) % this.tickRate.getPeriodTicks();
    }

    /**
     * Drops the owed time: the next update counts only its own elapsed time.
     */
    public void reset() {
        this.owedMicroseconds = 0L;
    }

    /**
     * Applies another tick rate without limiting the owed time: its period starts with the next tick.
     */
    private void changeTickRate(@NotNull TickRate changed) {
        if (!changed.equals(this.tickRate)) {
            this.tickRate   = changed;
            this.periodTick = 0;
        }
    }
}
