package org.fogofwarlabs.sc4j.net.transfer;

import org.jetbrains.annotations.NotNull;

/**
 * Gives the datagrams a second a {@link TransferService} sends to a peer: the rate the path to the peer carries beside its other traffic.
 *
 * @param <A> the type of the peers' addresses
 */
@FunctionalInterface
public interface DatagramRate<A> {
    /**
     * @param peer the peer
     * @return the datagrams a second to the peer, at least {@code 1}
     */
    int getDatagramRate(@NotNull A peer);
}
