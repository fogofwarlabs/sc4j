package org.fogofwarlabs.sc4j.engine.trigger.action;

import org.fogofwarlabs.sc4j.engine.trigger.RunningTrigger;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerAction;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerContext;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerTimers;
import org.jetbrains.annotations.NotNull;

/**
 * Pauses or resumes a timer ({@link TriggerContext#requireTimers}, {@link TriggerTimers#setPaused}). It does nothing for a timer the trigger
 * system does not have, and always finishes.
 */
public final class PauseTimerAction implements TriggerAction {
    private final int timer;
    private final boolean paused;

    /**
     * Creates a {@link PauseTimerAction} instance.
     *
     * @param timer  the timer index, at least {@code 0}
     * @param paused whether the timer is paused, instead of resumed
     */
    public PauseTimerAction(int timer, boolean paused) {
        this.timer  = timer;
        this.paused = paused;
    }

    /**
     * @return the timer index
     */
    public int getTimer() {
        return this.timer;
    }

    /**
     * @return {@code true} if the action pauses the timer, {@code false} if it resumes it
     */
    public boolean isPaused() {
        return this.paused;
    }


    /**
     * Runs the action for the player whose triggers run.
     * <p>
     * Pauses or resumes the timer.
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
            timers.setPaused(this.timer, this.paused);
        }

        return true;
    }
}
