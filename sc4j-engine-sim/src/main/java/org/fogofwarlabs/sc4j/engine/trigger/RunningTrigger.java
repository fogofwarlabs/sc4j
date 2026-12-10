package org.fogofwarlabs.sc4j.engine.trigger;

import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;

/**
 * Holds the execution state of one trigger for one player: whether its actions run, the action the next run resumes at, whether a wait action
 * waits, whether the trigger repeats and whether it is done. A trigger system keeps one running trigger per trigger and player and passes it to
 * the actions ({@link TriggerAction#execute}). The conditions are tested only while the actions do not run ({@link #isRunningActions()}).
 * <p>
 * The wait ({@link #getWait()}) belongs to an owner: the running trigger alone, or a wider owner such as all triggers of a player, whose
 * running triggers return the same wait. The trigger system counts each wait down once per update.
 * <p>
 * The engine default is {@link StandardRunningTrigger}. A game that keeps the execution state in its own memory implements this interface over
 * that memory ({@link StandardTriggerSystem.Builder#setRunningTriggerFactory}).
 * <p>
 * Determinism contract: the getters read only the state of the game; the setters change only that state and allocate nothing.
 */
public interface RunningTrigger {
    /**
     * @return the trigger
     */
    @NotNull Trigger getTrigger();

    /**
     * @return the player the trigger runs for
     */
    @NotNull Player getPlayer();

    /**
     * @return {@code true} if the actions run and the next run resumes at the action index, {@code false} if the next run tests the conditions
     */
    boolean isRunningActions();

    /**
     * Sets whether the conditions of the trigger held and its actions run until the last one finished.
     *
     * @param runningActions whether the actions run
     */
    void setRunningActions(boolean runningActions);

    /**
     * @return the index of the action the next run resumes at, {@code 0} while the actions do not run
     */
    int getActionIndex();

    /**
     * Sets the index of the action the next run resumes at.
     *
     * @param actionIndex the action index, {@code 0} while the actions do not run
     */
    void setActionIndex(int actionIndex);

    /**
     * @return {@code true} if a wait action of the trigger started a wait and waits for it to end, {@code false} otherwise
     */
    boolean isWaiting();

    /**
     * Sets whether a wait action of the trigger started a wait and waits for it to end.
     *
     * @param waiting whether the wait action waits
     */
    void setWaiting(boolean waiting);

    /**
     * Returns the wait the wait actions of the trigger start and wait for: the trigger's own or one shared by a wider owner. The same wait is
     * returned on every call.
     *
     * @return the wait
     */
    @NotNull TriggerWait getWait();

    /**
     * Checks whether a wait action of the trigger can start a wait: the trigger does not wait and the wait of its owner does not run.
     *
     * @return {@code true} if a wait can start, {@code false} otherwise
     */
    default boolean canStartWait() {
        return !this.isWaiting() && !this.getWait().isRunning();
    }

    /**
     * @return {@code true} if the trigger runs again each time its conditions hold, {@code false} if it is done after one run
     */
    boolean isRepeating();

    /**
     * Sets whether the trigger runs again each time its conditions hold.
     *
     * @param repeating whether the trigger repeats
     */
    void setRepeating(boolean repeating);

    /**
     * @return {@code true} if the trigger ran and does not repeat, {@code false} otherwise
     */
    boolean isDone();

    /**
     * Sets whether the trigger is done.
     *
     * @param done whether the trigger is done
     */
    void setDone(boolean done);
}
