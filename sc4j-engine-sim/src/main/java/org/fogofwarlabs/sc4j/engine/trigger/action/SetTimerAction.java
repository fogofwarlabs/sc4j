package org.fogofwarlabs.sc4j.engine.trigger.action;

import org.fogofwarlabs.sc4j.engine.trigger.*;
import org.jetbrains.annotations.NotNull;

/**
 * Changes the remaining time of a timer by a time in the time unit of the timers ({@link TriggerContext#requireTimers},
 * {@link TriggerTimers#set}, {@link ValueOperation}), to {@code 0} at the least. It does nothing for a timer the trigger system does not have,
 * and always finishes.
 */
public final class SetTimerAction implements TriggerAction {
    private final int timer;
    private final @NotNull ValueOperation operation;
    private final int time;

    /**
     * Creates a {@link SetTimerAction} instance.
     *
     * @param timer     the timer index, at least {@code 0}
     * @param operation how the time changes the remaining time
     * @param time      the time, in the time unit of the timers
     */
    public SetTimerAction(int timer, @NotNull ValueOperation operation, int time) {
        this.timer     = timer;
        this.operation = operation;
        this.time      = time;
    }

    /**
     * @return the timer index
     */
    public int getTimer() {
        return this.timer;
    }

    /**
     * @return how the time changes the remaining time
     */
    public @NotNull ValueOperation getOperation() {
        return this.operation;
    }

    /**
     * @return the time, in the time unit of the timers
     */
    public int getTime() {
        return this.time;
    }


    /**
     * Runs the action for the player whose triggers run.
     * <p>
     * Changes the remaining time of the timer.
     *
     * @param context the context of the evaluation
     * @param trigger the running trigger
     * @return {@code true}: the action finishes
     * @throws IllegalStateException if the context has no timers
     */
    @Override
    public boolean execute(@NotNull TriggerContext context, @NotNull RunningTrigger trigger) {
        TriggerTimers timers = context.requireTimers();

        if (this.timer >= 0 && this.timer < timers.getCount()) {
            timers.set(this.timer, this.operation.apply(timers.get(this.timer), this.time));
        }

        return true;
    }
}
