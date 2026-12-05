package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepTransport;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Carries the tick-stamped inputs of a session between its participants: a {@link LockstepTransport} whose turn sequence number is the game
 * tick the turn runs on. Every participant sends one input per tick, in tick order without gap, so the {@code n}-th turn of a participant
 * is its input of tick {@code n}. The receive ({@link #receiveTurns()}) is the barrier of the confirmed ticks: it takes the next tick once the
 * input of every participant arrived, with the departures and the waiting state of {@link LockstepTransport}.
 * <p>
 * A tick-stamped session also reads the inputs that arrived before their tick is confirmed ({@link #getHeldTurns}, {@link #peekTurn}) to
 * correct its predictions early. A transport that measures the other participants' timing offers it as {@link PeerTiming}
 * ({@link #getPeerTiming()}); without it a session never holds a tick to let the others catch up.
 * <p>
 * Determinism contract: the confirmed ticks are the same on every machine, with the same inputs in the same order (the transport's execution
 * order); the peeked inputs only steer when a machine runs a tick, never what a confirmed tick holds.
 */
public interface TickInputTransport extends LockstepTransport {
    /**
     * @return every participant's peer in execution order, the local one included
     */
    @NotNull List<@NotNull LockstepPeer> getPeers();

    /**
     * Returns how many inputs of a participant the transport holds without gap from its first one: the participant's inputs of the ticks
     * below the returned count arrived. A participant that departed holds no input past its last one.
     *
     * @param peer the participant
     * @return the count of the participant's inputs held without gap, the local participant's sent inputs for itself
     */
    int getHeldTurns(@NotNull LockstepPeer peer);

    /**
     * Returns a held input of a participant without taking it: the receive still takes it at its tick.
     *
     * @param peer the participant
     * @param tick the tick of the input
     * @return the input bytes, without copying, or {@code null} if the transport does not hold it (not arrived yet, or forgotten after its tick was confirmed)
     */
    byte @Nullable [] peekTurn(@NotNull LockstepPeer peer, int tick);

    /**
     * @return the timing of the other participants as the transport measures it, or {@code null} for a transport that measures none
     */
    default @Nullable PeerTiming getPeerTiming() {
        return null;
    }
}
