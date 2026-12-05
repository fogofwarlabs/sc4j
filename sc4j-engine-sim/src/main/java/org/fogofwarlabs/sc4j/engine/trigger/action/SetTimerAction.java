package org.fogofwarlabs.sc4j.engine.trigger.action;

import org.fogofwarlabs.sc4j.engine.trigger.RunningTrigger;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerAction;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerContext;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerTimers;
import org.jetbrains.annotations.NotNull;

/**
 * Sets a timer of the trigger system to a time in the time unit of the timers ({@link TriggerTimers#set}), through the timers of the context
 * ({@link TriggerContext#requireTimers}). It does nothing for a timer the trigger system does not have, and always finishes.
 */
public final class SetTimerAction implements TriggerAction {
    private final int timer;
    private final int time;

    /**
     * Creates a {@link SetTimerAction} instance.
     *
     * @param timer the timer index, at least {@code 0}
     * @param time  the time the timer counts down from, in the time unit of the timers
     */
    public SetTimerAction(int timer, int time) {
        this.timer = timer;
        this.time  = time;
    }

    /**
     * @return the timer index
     */
    public int getTimer() {
        return this.timer;
    }

    /**
     * @return the time the timer counts down from, in the time unit of the timers
     */
    public int getTime() {
        return this.time;
    }


    /**
     * Runs the action for the player whose triggers run.
     * <p>
     * Sets the timer.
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
            timers.set(this.timer, this.time);
        }

        return true;
    }
}
