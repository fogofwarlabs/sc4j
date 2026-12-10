package org.fogofwarlabs.sc4j.engine.net.transport;

import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.net.DatagramLink;
import org.fogofwarlabs.sc4j.net.GameNetwork;
import org.jetbrains.annotations.NotNull;

/**
 * Names where one participant of a network session receives its datagrams: the participant and its address on the network
 * ({@link GameNetwork}, {@link DatagramLink}).
 *
 * @param <A> the type of the network's addresses
 */
public final class PeerRoute<A> {
    private final @NotNull LockstepPeer peer;
    private final @NotNull A address;

    /**
     * Creates a {@link PeerRoute} instance.
     *
     * @param peer    the participant
     * @param address the participant's address on the network
     */
    public PeerRoute(@NotNull LockstepPeer peer, @NotNull A address) {
        this.peer    = peer;
        this.address = address;
    }

    /**
     * @return the participant
     */
    public @NotNull LockstepPeer getPeer() {
        return this.peer;
    }

    /**
     * @return the participant's address on the network
     */
    public @NotNull A getAddress() {
        return this.address;
    }


    /**
     * @return the participant and its address, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        return this.peer + " at " + this.address;
    }
}
