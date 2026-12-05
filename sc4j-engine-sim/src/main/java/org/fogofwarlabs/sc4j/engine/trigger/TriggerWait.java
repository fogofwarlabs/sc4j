package org.fogofwarlabs.sc4j.engine.trigger;

/**
 * Holds a wait of triggers: the time the wait actions of its owner wait, in the wait unit of the trigger system that runs them (ticks by
 * default; {@link TriggerWaitUnit}, {@link TriggerContext#getWaitCountdown()}). The owner is one running trigger ({@link StandardRunningTrigger}
 * holds a wait of its own) or wider than one running trigger, such as all triggers of a player: its running triggers share the wait
 * ({@link RunningTrigger#getWait()}), so while a wait one of them started runs, the wait actions of the others cannot start one
 * ({@link RunningTrigger#canStartWait()}).
 * <p>
 * The trigger system counts every wait of its running triggers down once per update, a shared wait once for all its running triggers
 * ({@link #countDown}). A wait of {@link #WITHOUT_EXPIRY} does not count down: it runs until the game ends it ({@link #end()}).
 * <p>
 * Determinism contract: the wait changes only through its calls and the game state it lives in, allocates nothing and is part of the state hash
 * and the snapshot of whoever stores it.
 */
public interface TriggerWait {
    /**
     * The time of a wait that does not expire: the countdown leaves it, and it runs until the game ends it.
     */
    int WITHOUT_EXPIRY = Integer.MAX_VALUE;

    /**
     * @return {@code true} if the wait runs, so its owner waits, {@code false} otherwise
     */
    boolean isRunning();

    /**
     * @return the time the wait still runs, in the wait unit: {@code 0} if it does not run or ran out, {@link #WITHOUT_EXPIRY} for a wait without expiry
     */
    int getRemaining();

    /**
     * Starts the wait: the owner waits for a time.
     *
     * @param time the time, in the wait unit; {@code 0} or less starts no wait, {@link #WITHOUT_EXPIRY} waits until the game ends the wait
     */
    void start(int time);

    /**
     * Ends the wait: the owner no longer waits.
     */
    void end();


    /**
     * Counts the wait down by a time, to {@code 0} at the least: a wait that runs out no longer runs. A wait that does not run and a wait of
     * {@link #WITHOUT_EXPIRY} stay as they are.
     *
     * @param time the time that passed, in the wait unit
     */
    void countDown(int time);
}
