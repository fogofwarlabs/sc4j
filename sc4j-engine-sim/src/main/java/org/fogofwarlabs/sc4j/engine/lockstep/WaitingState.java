package org.fogofwarlabs.sc4j.engine.lockstep;

import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Tells whom the all-turns barrier of a lockstep transport awaits ({@link LockstepTransport#getWaitingState()}): the awaited and overdue
 * participants, the state of the connection to each of them and the countdown of the wait, which a client presents (a waiting dialog) and a
 * person may end by dropping the overdue participants ({@link LockstepTransport#dropWaitingPeers()}). The engine standard is
 * {@link WaitingPeers}; a transport with a waiting rule of its own implements the interface and keeps its own countdown.
 * <p>
 * The countdown follows the state's {@link WaitPolicy}, which may hold it; by default it never holds ({@link WaitPolicy#NEVER_HOLDS}).
 * <p>
 * The waiting state is not part of the simulation: a drop changes the game only through the transport's departure, which every machine takes
 * at the same turn step.
 */
public interface WaitingState {
    /**
     * @return {@code true} if the barrier awaits a participant, {@code false} otherwise
     */
    boolean isWaiting();

    /**
     * @return the awaited participants in the order they were first awaited
     */
    @NotNull List<@NotNull LockstepPeer> getAwaitedPeers();

    /**
     * @return the awaited participants that are overdue, in the order they were first awaited
     */
    @NotNull List<@NotNull LockstepPeer> getOverduePeers();

    /**
     * Returns the countdown of the wait: the time until the overdue participants are dropped, or until a person may drop them for a transport
     * that drops only on a person's request.
     *
     * @return the time in milliseconds, {@code 0} or more, or {@code -1} while no countdown runs (no participant is overdue)
     */
    long getCountdownMillis();

    /**
     * @param peer an awaited participant
     * @return the state of the connection to the participant, {@link ConnectionState#CONNECTED} for a transport that cannot tell
     */
    @NotNull ConnectionState getConnectionState(@NotNull LockstepPeer peer);

    /**
     * @return the policy that may hold the countdown
     */
    @NotNull WaitPolicy getWaitPolicy();

    /**
     * Sets the policy that may hold the countdown, from the next update of the state on.
     *
     * @param policy the policy
     */
    void setWaitPolicy(@NotNull WaitPolicy policy);


    /**
     * Requests the drop of an overdue participant on a person's request; the transport drops it at its next receive. The state refuses a
     * participant that is not overdue; a transport that drops only all overdue participants at once refuses every single request.
     *
     * @param peer the participant
     * @return {@code true} if the participant will be dropped, {@code false} if the state refuses the request
     */
    boolean requestDrop(@NotNull LockstepPeer peer);
}
