package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.engine.lockstep.DepartureReason;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepTransport;
import org.fogofwarlabs.sc4j.engine.lockstep.PeerDeparture;
import org.fogofwarlabs.sc4j.engine.lockstep.WaitingState;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Tells a client how this machine's part of a network game stands and takes a person's network actions: the participants, the departures,
 * whom the session awaits ({@link #getWaitingState()}), the statistics, the drop of the overdue participants and the leave. A client reads a
 * game's network through it ({@link GameSession#getNetworkStatus()}), for example the engine's waiting dialog, whatever drives the game: every
 * {@link NetworkSession} is one, and a game with its own network driver and turn format implements it for its driver and passes it to the
 * network session of the driver ({@link SessionFactory}).
 */
public interface SessionStatus {
    /**
     * @return the participants of the session in execution order, the local one included
     */
    @NotNull SessionRoster getRoster();

    /**
     * @return the departures the session took from its transport so far, in their order
     */
    @NotNull List<@NotNull PeerDeparture> getDepartures();

    /**
     * @return the transport's waiting state of the session, or {@code null} for a transport that never drops a participant
     */
    @Nullable WaitingState getWaitingState();

    /**
     * @return what the session counted and measured so far
     */
    @NotNull SessionStatistics getStatistics();

    /**
     * @return {@code true} if every tick that ran is final and ran with its final inputs, {@code false} otherwise
     */
    boolean isSettled();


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
