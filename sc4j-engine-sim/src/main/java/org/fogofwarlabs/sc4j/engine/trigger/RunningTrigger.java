package org.fogofwarlabs.sc4j.engine.trigger;

import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;

/**
 * Holds the execution state of one trigger for one player: whether its actions run and the action the next run resumes at, whether a wait
 * action of the trigger waits and the wait it waits for, whether the trigger repeats and whether it is done. A trigger system keeps one running
 * trigger per trigger and player and hands it to the actions ({@link TriggerAction#execute}); an action that does not finish keeps its state here
 * between runs. A trigger walk tests the conditions only while the actions do not run ({@link #isRunningActions()}), so a trigger whose action
 * did not finish resumes at it, whichever action it is, without testing its conditions again.
 * <p>
 * The wait ({@link #getWait()}) belongs to an owner: the running trigger alone, or an owner wider than one running trigger, such as all triggers
 * of a player, whose running triggers return the same wait. A wait action tells a wait it started ({@link #isWaiting()}) from a wait of the owner
 * that another trigger started and that blocks it ({@link #canStartWait()}); the trigger system counts each wait down once per update.
 * <p>
 * The engine default is {@link StandardRunningTrigger}, which holds the state and a wait of its own in its own fields. A game that keeps the
 * execution state of its triggers in its own memory, such as execution flags, an action cursor and the waits of its players that the game's
 * memory writes change, implements this interface over that memory: the engine actions then run on the game's state, and the standard trigger
 * system walks it when the game creates its running triggers ({@link StandardTriggerSystem.Builder#setRunningTriggerFactory}).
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
     * @return {@code true} if the conditions of the trigger held and its actions run until the last one finished, so the next run resumes at the action index without testing the conditions, {@code false} if the next run tests the conditions first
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
     * Returns the wait the wait actions of the trigger start and wait for: the trigger's own, or the wait of an owner wider than the trigger that
     * the running triggers of the owner share. A running trigger returns the same wait from the time its trigger system takes it on.
     *
     * @return the wait
     */
    @NotNull TriggerWait getWait();

    /**
     * Checks whether a wait action of the trigger can start a wait now: the trigger does not wait and the wait of its owner does not run. While a
     * wait that another running trigger of the owner started runs, a wait action of this trigger cannot start one.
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
     * @return {@code true} if the trigger ran and does not repeat, so it does not run again, {@code false} otherwise
     */
    boolean isDone();

    /**
     * Sets whether the trigger is done.
     *
     * @param done whether the trigger is done
     */
    void setDone(boolean done);
}
