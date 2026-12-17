package org.fogofwarlabs.sc4j.engine.trigger;

/**
 * Holds a wait of triggers: the time the wait actions of its owner wait, in the wait unit of the trigger system ({@link TriggerWaitUnit}). The
 * owner is one running trigger or a wider owner whose running triggers share the wait ({@link RunningTrigger#getWait()},
 * {@link RunningTrigger#canStartWait()}).
 * <p>
 * The trigger system counts every wait down once per update ({@link #countDown}). A wait of {@link #WITHOUT_EXPIRY} runs until {@link #end()}.
 * <p>
 * Determinism contract: the wait changes only through its calls and the simulation state it lives in, allocates nothing and is part of the state hash
 * and the snapshot of whoever stores it.
 */
public interface TriggerWait {
    /**
     * The time of a wait that does not count down and runs until it is ended.
     */
    int WITHOUT_EXPIRY = Integer.MAX_VALUE;

    /**
     * @return {@code true} if the wait runs, {@code false} otherwise
     */
    boolean isRunning();

    /**
     * @return the remaining time in the wait unit, {@code 0} if the wait does not run, {@link #WITHOUT_EXPIRY} for a wait without expiry
     */
    int getRemaining();

    /**
     * Starts the wait for a time.
     *
     * @param time the time in the wait unit; {@code 0} or less starts no wait, {@link #WITHOUT_EXPIRY} waits until {@link #end()}
     */
    void start(int time);

    /**
     * Ends the wait.
     */
    void end();


    /**
     * Counts the wait down by a time, to {@code 0} at the least. A wait that does not run and a wait of {@link #WITHOUT_EXPIRY} stay as they
     * are.
     *
     * @param time the time that passed, in the wait unit
     */
    void countDown(int time);
}
