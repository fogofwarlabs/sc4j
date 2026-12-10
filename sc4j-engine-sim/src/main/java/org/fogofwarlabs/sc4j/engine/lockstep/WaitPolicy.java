package org.fogofwarlabs.sc4j.engine.lockstep;

import org.jetbrains.annotations.NotNull;

/**
 * Decides whether the countdown of a waiting state holds while overdue participants are awaited ({@link WaitingState#setWaitPolicy}). A held
 * countdown does not drop the awaited participants. The policy affects only this machine's countdown, not the turns.
 */
@FunctionalInterface
public interface WaitPolicy {
    /**
     * The policy of a countdown that never holds: it always counts down.
     */
    @NotNull WaitPolicy NEVER_HOLDS = (waiting, waitedMillis) -> false;

    /**
     * Tests whether the countdown holds; called at every update of the waiting state while a participant is overdue.
     *
     * @param waiting      the waiting state, with its awaited participants and their connection states
     * @param waitedMillis the time since the wait started, in milliseconds of the transport's clock
     * @return {@code true} if the countdown holds, {@code false} if it counts down
     */
    boolean holdsCountdown(@NotNull WaitingState waiting, long waitedMillis);
}
