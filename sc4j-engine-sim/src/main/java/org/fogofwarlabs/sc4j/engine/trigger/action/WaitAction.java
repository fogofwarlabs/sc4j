package org.fogofwarlabs.sc4j.engine.trigger.action;

import org.fogofwarlabs.sc4j.engine.trigger.RunningTrigger;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerAction;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerContext;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerWait;
import org.jetbrains.annotations.NotNull;

/**
 * Waits a time in the wait unit of the trigger system (ticks by default, {@link TriggerContext#getWaitCountdown()}): the trigger stops at the
 * action until the wait ends. The action starts the wait of its running trigger ({@link RunningTrigger#getWait()}) when a wait can start
 * ({@link RunningTrigger#canStartWait()}); while a wait that another trigger of the same owner started runs, the action waits without a wait of
 * its own and starts it once that wait ended. It finishes in the first run in which the wait it started no longer runs. A time of
 * {@link TriggerWait#WITHOUT_EXPIRY} waits until the game ends the wait ({@link TriggerWait#end()}); a time of {@code 0} or less finishes at once.
 */
public final class WaitAction implements TriggerAction {
    private final int time;

    /**
     * Creates a {@link WaitAction} instance.
     *
     * @param time the time to wait, in the wait unit of the trigger system, or {@link TriggerWait#WITHOUT_EXPIRY}
     */
    public WaitAction(int time) {
        this.time = time;
    }

    /**
     * @return the time to wait, in the wait unit of the trigger system, or {@link TriggerWait#WITHOUT_EXPIRY}
     */
    public int getTime() {
        return this.time;
    }


    /**
     * Runs the action for the player whose triggers run.
     * <p>
     * Starts the wait when a wait can start and finishes once the wait it started no longer runs.
     *
     * @param context the context of the evaluation
     * @param trigger the running trigger
     * @return {@code true} if the wait the action started ended, {@code false} while the trigger waits
     */
    @Override
    public boolean execute(@NotNull TriggerContext context, @NotNull RunningTrigger trigger) {
        TriggerWait wait = trigger.getWait();

        if (!trigger.isWaiting()) {
            if (!trigger.canStartWait()) {
                return false;
            }

            wait.start(this.time);
            trigger.setWaiting(true);
        }

        if (wait.isRunning()) {
            return false;
        }

        trigger.setWaiting(false);

        return true;
    }
}
