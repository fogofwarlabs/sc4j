package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepTransport;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Carries the tick-stamped inputs of a session between its participants: a {@link LockstepTransport} whose turn sequence number is the game
 * tick. Every participant sends one input per tick without gap, so the {@code n}-th turn of a participant is its input of tick {@code n}.
 * {@link #receiveTurns()} takes the next tick once the input of every participant has arrived.
 * <p>
 * {@link #getHeldTurns} and {@link #peekTurn} read inputs that arrived before their tick is confirmed. {@link #findPeerTiming()} reports the
 * other participants' timing, if the transport measures it.
 * <p>
 * Determinism contract: the confirmed ticks are the same on every machine, with the same inputs in the transport's execution order; peeked
 * inputs only steer when a machine runs a tick, never what a confirmed tick holds.
 */
public interface TickInputTransport extends LockstepTransport {
    /**
     * @return every participant's peer in execution order, the local one included
     */
    @NotNull List<@NotNull LockstepPeer> getPeers();

    /**
     * Returns how many inputs of a participant have arrived without gap from its first one. A departed participant holds no input past its
     * last one.
     *
     * @param peer the participant
     * @return the count of the participant's inputs held without gap; for the local participant its sent inputs
     */
    int getHeldTurns(@NotNull LockstepPeer peer);

    /**
     * Returns a held input of a participant without taking it.
     *
     * @param peer the participant
     * @param tick the tick of the input
     * @return the input bytes, not copied, or {@code null} if the transport does not hold it
     */
    byte @Nullable [] peekTurn(@NotNull LockstepPeer peer, int tick);

    /**
     * @return the timing of the other participants as the transport measures it, or {@code null} for a transport that measures none
     */
    default @Nullable PeerTiming findPeerTiming() {
        return null;
    }
}
