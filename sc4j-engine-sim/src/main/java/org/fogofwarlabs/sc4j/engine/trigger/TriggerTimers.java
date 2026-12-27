package org.fogofwarlabs.sc4j.engine.trigger;

import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.tick.GameClock;
import org.fogofwarlabs.sc4j.engine.trigger.action.SetTimerAction;
import org.fogofwarlabs.sc4j.engine.trigger.condition.ElapsedTimeCondition;
import org.fogofwarlabs.sc4j.engine.trigger.condition.TimerCondition;
import org.jetbrains.annotations.NotNull;

/**
 * Holds the timers of a trigger system: countdowns that the timer conditions read and the timer actions set and pause. A timer at {@code 0} has
 * run out or was never set. The trigger system counts every timer that is not paused down by the ticks between its runs. The engine default is
 * {@link StandardTriggerTimers}, which counts ticks.
 * <p>
 * The timers define the time unit of the triggers: the times of {@link TimerCondition},
 * {@link SetTimerAction} and {@link #getElapsedTime} are in that unit. Timers in another unit
 * convert the ticks they are counted down by and keep the remainder of a unit as part of their state.
 * <p>
 * Determinism contract: the timers change only through {@link #set}, {@link #setPaused}, {@link #countDown} and the simulation state they live
 * in, allocate nothing and are part of the state hash and the snapshot of whoever stores them.
 */
public interface TriggerTimers {
    /**
     * @return the number of timers
     */
    int getCount();

    /**
     * Returns the time a timer still counts down, in the time unit of the timers.
     *
     * @param timer the timer index, {@code 0} up to the count minus one
     * @return the remaining time, {@code 0} for a timer that ran out or was never set
     * @throws IndexOutOfBoundsException if the timer index is out of range
     */
    int get(int timer);

    /**
     * Sets a timer. A paused timer stays paused.
     *
     * @param timer the timer index, {@code 0} up to the count minus one
     * @param time  the time the timer counts down from, in the time unit of the timers; a negative value counts as {@code 0}
     * @throws IndexOutOfBoundsException if the timer index is out of range
     */
    void set(int timer, int time);

    /**
     * Checks whether a timer is paused.
     *
     * @param timer the timer index, {@code 0} up to the count minus one
     * @return {@code true} if the timer keeps its time, {@code false} if it counts down
     * @throws IndexOutOfBoundsException if the timer index is out of range
     */
    boolean isPaused(int timer);

    /**
     * Sets whether a timer is paused. A paused timer keeps its time; every timer starts unpaused.
     *
     * @param timer  the timer index, {@code 0} up to the count minus one
     * @param paused whether the timer is paused
     * @throws IndexOutOfBoundsException if the timer index is out of range
     */
    void setPaused(int timer, boolean paused);

    /**
     * Returns the elapsed time of a game in the time unit of the timers
     * ({@link ElapsedTimeCondition}).
     * <p>
     * The default returns the game time in ticks ({@link GameClock#getGameTime()}).
     *
     * @param game the game whose triggers run
     * @return the elapsed time
     */
    default int getElapsedTime(@NotNull Game game) {
        return game.getClock().getGameTime();
    }


    /**
     * Counts every timer that is not paused down by the time of a number of ticks, to {@code 0} at the least.
     *
     * @param ticks the ticks that passed
     */
    void countDown(int ticks);
}
