package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.engine.lockstep.DepartureReason;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepTransport;
import org.fogofwarlabs.sc4j.engine.lockstep.PeerDeparture;
import org.fogofwarlabs.sc4j.engine.lockstep.WaitingState;
import org.fogofwarlabs.sc4j.engine.timeline.TimelineCosts;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Reports the state of this machine's part of a network game and takes a person's network actions: participants, departures, waiting state,
 * statistics, the drop of overdue participants and the leave. Every {@link NetworkSession} implements it; a game with its own network driver
 * implements it for that driver ({@link SessionFactory}). A client reads it through {@link GameSession#findNetworkStatus()}.
 */
public interface SessionStatus {
    /**
     * @return the participants of the session in execution order, the local one included
     */
    @NotNull SessionRoster getRoster();

    /**
     * @return the departures the session took from its transport so far, in their order, including a drop of the local participant by the others
     */
    @NotNull List<@NotNull PeerDeparture> getDepartures();

    /**
     * @return the transport's waiting state of the session, or {@code null} for a transport that never drops a participant
     */
    @Nullable WaitingState findWaitingState();

    /**
     * @return what the session counted and measured so far
     */
    @NotNull SessionStatistics getStatistics();

    /**
     * @return {@code true} if every tick that ran is final and ran with its final inputs, {@code false} otherwise
     */
    boolean isSettled();

    /**
     * Finds the measured costs of the timeline the session runs its game on, which a profile of the session reads.
     *
     * @return the costs, or {@code null} (the default) for a session without a timeline
     */
    default @Nullable TimelineCosts findTimelineCosts() {
        return null;
    }


    /**
     * Drops the overdue participants on a person's request ({@link LockstepTransport#dropWaitingPeers()}).
     */
    void dropWaitingPeers();

    /**
     * Leaves the session through its transport ({@link LockstepTransport#leave}).
     *
     * @param reason the departure reason, such as {@link DepartureReason#LEAVE}
     */
    void leave(@NotNull DepartureReason reason);
}
