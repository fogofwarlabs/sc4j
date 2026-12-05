package org.fogofwarlabs.sc4j.engine.trigger.condition;

import org.fogofwarlabs.sc4j.engine.trigger.Comparison;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerCondition;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerContext;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerTimers;
import org.jetbrains.annotations.NotNull;

/**
 * Holds when the time a timer of the trigger system still counts down ({@link TriggerTimers#get}) compares with a time in the time unit of the
 * timers, through the timers of the context ({@link TriggerContext#requireTimers}). It does not hold for a timer the trigger system does not have.
 */
public final class TimerCondition implements TriggerCondition {
    private final int timer;
    private final @NotNull Comparison comparison;
    private final int time;

    /**
     * Creates a {@link TimerCondition} instance.
     *
     * @param timer      the timer index, at least {@code 0}
     * @param comparison how the remaining time compares with the time
     * @param time       the time, in the time unit of the timers
     */
    public TimerCondition(int timer, @NotNull Comparison comparison, int time) {
        this.timer      = timer;
        this.comparison = comparison;
        this.time       = time;
    }

    /**
     * @return the timer index
     */
    public int getTimer() {
        return this.timer;
    }

    /**
     * @return how the remaining time compares with the time
     */
    public @NotNull Comparison getComparison() {
        return this.comparison;
    }

    /**
     * @return the time the remaining time is compared with, in the time unit of the timers
     */
    public int getTime() {
        return this.time;
    }


    /**
     * Tests the condition for the player whose triggers run.
     * <p>
     * Compares the remaining time of the timer with the time.
     *
     * @param context the context of the evaluation
     * @return {@code true} if the condition holds, {@code false} otherwise
     * @throws IllegalStateException if the context has no timers
     */
    @Override
    public boolean test(@NotNull TriggerContext context) {
        TriggerTimers timers = context.requireTimers();

        return this.timer >= 0 && this.timer < timers.getCount() && this.comparison.test(timers.get(this.timer), this.time);
    }
}
