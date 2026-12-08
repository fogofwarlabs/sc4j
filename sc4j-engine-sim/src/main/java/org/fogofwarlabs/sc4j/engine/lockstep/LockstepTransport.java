package org.fogofwarlabs.sc4j.engine.lockstep;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Carries the turns of a lockstep session between its participants: the local participant sends one turn per turn step, and a receive takes
 * the next turn of every participant once all of them arrived (the all-turns barrier). The transport carries turn bytes unchanged; what a turn
 * holds is the session's format (the engine {@link CommandTurn}s, or a mod's own protocol).
 * <p>
 * The local participant's own turns come back to it through the receive like every other participant's, so every machine executes the same
 * turns in the same order. A turn sent now is received after the turns already in transit ({@link #getTurnsInTransit()}): the number of turns
 * the session keeps in transit is its latency.
 * <p>
 * Determinism contract: the received turns of one turn step are the same on every machine, in the same order (the transport's execution
 * order). A transport may use a clock for its timeouts and retransmissions; what it delivers does not depend on it.
 */
public interface LockstepTransport {
    /**
     * @return the local turns sent and not yet received back
     */
    int getTurnsInTransit();


    /**
     * Sends the local participant's next turn. The transport copies the bytes; the caller may reuse the array.
     *
     * @param turn the turn bytes
     */
    void sendTurn(byte @NotNull [] turn);

    /**
     * Takes the next turn of every participant once all of them arrived. The list and its turns may be the transport's own, reused at its next
     * receive: the caller reads them before it receives again.
     *
     * @return the participants' turns in execution order, or {@code null} while a participant's turn is missing
     */
    @Nullable List<@NotNull PeerTurn> receiveTurns();

    /**
     * Takes the departures of the participants that the receives since the previous call no longer waited for: a departure is reported at
     * the first receive without a turn of the participant, on every machine the same turn step. A transport without departures reports none.
     *
     * @return the departures in the order of the receives, the participants' execution order within one receive; empty if there is none
     */
    default @NotNull List<@NotNull PeerDeparture> takeDepartures() {
        return List.of();
    }

    /**
     * Returns the waiting state of the all-turns barrier: the awaited and overdue participants, their connection states and the countdown.
     *
     * @return the waiting state, or {@code null} if the transport never drops a participant
     */
    default @Nullable WaitingState getWaitingState() {
        return null;
    }

    /**
     * @return the local participant's departure once the session ended for it ({@link DepartureKind#LEFT} after its own leave, {@link DepartureKind#DROPPED} once the others dropped it), or {@code null} while it takes part
     */
    default @Nullable PeerDeparture getLocalDeparture() {
        return null;
    }

    /**
     * Leaves the session: the other participants take the local participant's departure ({@link #takeDepartures()}) once they received every
     * turn sent before it. A transport without departures ignores it.
     *
     * @param reason the departure reason
     */
    default void leave(@NotNull DepartureReason reason) {
    }

    /**
     * Drops the overdue participants a person may drop now ({@link WaitingState#canRequestDrop}), on a person's request. A transport without
     * waiting state ignores it.
     *
     * @implSpec Requests the drop of every overdue participant of the waiting state ({@link WaitingState#requestDrop}); the transport drops
     *         the accepted ones at its next receive.
     */
    default void dropWaitingPeers() {
        WaitingState waiting = this.getWaitingState();

        if (waiting == null) {
            return;
        }

        for (LockstepPeer peer : waiting.getOverduePeers()) {
            waiting.requestDrop(peer);
        }
    }
}
