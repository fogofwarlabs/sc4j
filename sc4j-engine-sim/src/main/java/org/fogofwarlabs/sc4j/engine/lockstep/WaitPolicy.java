package org.fogofwarlabs.sc4j.engine.lockstep;

import org.jetbrains.annotations.NotNull;

/**
 * Decides whether the countdown of a waiting state holds at its count instead of counting down while overdue participants are awaited
 * ({@link WaitingState#setWaitPolicy}), for example while the network opens the connection to an awaited participant again. A held countdown
 * does not reach its end, so the waiting state does not drop the awaited participants by itself. The policy changes only this machine's
 * countdown and nothing in the turns, so the game stays the same on every machine.
 */
@FunctionalInterface
public interface WaitPolicy {
    /**
     * The policy of a countdown that never holds: it always counts down.
     */
    @NotNull WaitPolicy NEVER_HOLDS = (waiting, waitedMillis) -> false;

    /**
     * Tells whether the countdown holds at its count, asked at every update of the waiting state while a participant is overdue.
     *
     * @param waiting      the waiting state, with its awaited participants and their connection states
     * @param waitedMillis the time since the wait started, in milliseconds of the transport's clock
     * @return {@code true} if the countdown holds, {@code false} if it counts down
     */
    boolean holdsCountdown(@NotNull WaitingState waiting, long waitedMillis);
}
