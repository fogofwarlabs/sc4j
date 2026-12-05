package org.fogofwarlabs.sc4j.engine.trigger;

import org.fogofwarlabs.sc4j.engine.game.Game;
import org.jetbrains.annotations.NotNull;

/**
 * Holds the timers of a trigger system: a number of countdowns, which the timer conditions read and the timer actions set, and the time unit of
 * its triggers. A timer at {@code 0} has run out or was never set; the trigger system counts every timer down by the ticks between its runs. The
 * engine default storage is {@link StandardTriggerTimers}, which counts ticks; a game may supply its own, for example timers that live in its own
 * memory, which its memory writes change and whose state hash and snapshot its own state covers.
 * <p>
 * The timers count in their own time unit: ticks by default, or a unit of the game such as game seconds. The time the conditions and actions
 * compare and set ({@link org.fogofwarlabs.sc4j.engine.trigger.condition.TimerCondition},
 * {@link org.fogofwarlabs.sc4j.engine.trigger.action.SetTimerAction}) is in that unit, and so is the elapsed time of the game the elapsed-time
 * condition reads ({@link #getElapsedTime}). Timers in another unit than ticks convert the ticks they are counted down by and keep what is left
 * of a unit as part of their state.
 * <p>
 * Determinism contract: the timers change only through {@link #set}, {@link #countDown} and the game state they live in, allocate nothing and are
 * part of the state hash and the snapshot of whoever stores them.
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
     * Sets a timer.
     *
     * @param timer the timer index, {@code 0} up to the count minus one
     * @param time  the time the timer counts down from, in the time unit of the timers; a negative value counts as {@code 0}
     * @throws IndexOutOfBoundsException if the timer index is out of range
     */
    void set(int timer, int time);

    /**
     * Returns the time that advanced a game, in the time unit of the timers: what the elapsed-time condition compares
     * ({@link org.fogofwarlabs.sc4j.engine.trigger.condition.ElapsedTimeCondition}).
     * <p>
     * The default returns the game time in ticks ({@link org.fogofwarlabs.sc4j.engine.game.tick.GameClock#getGameTime()}).
     *
     * @param game the game whose triggers run
     * @return the elapsed time
     */
    default int getElapsedTime(@NotNull Game game) {
        return game.getClock().getGameTime();
    }


    /**
     * Counts every timer down by the time of a number of ticks, to {@code 0} at the least.
     *
     * @param ticks the ticks that passed
     */
    void countDown(int ticks);
}
