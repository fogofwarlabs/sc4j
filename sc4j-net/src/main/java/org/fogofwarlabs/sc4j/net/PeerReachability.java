package org.fogofwarlabs.sc4j.net;

import org.jetbrains.annotations.NotNull;

/**
 * Tells whether the peers of a {@link GameNetwork} can be reached and holds the connections to them. On a network of plain sockets every
 * peer is reachable at once and the connection calls do nothing ({@link #direct()}); a network over connections (Beacon.Link channels) opens
 * a connection to a peer it connects ({@link #connect}), opens it again while the peer is kept ({@link #keep}), and closes it when the peer is
 * disconnected. A network that measures its connections tells the round trip time to a peer ({@link #getRoundTripMillis}).
 *
 * @param <A> the type of the network's addresses
 */
public interface PeerReachability<A> {
    /**
     * The round trip time of a peer whose round trip was not measured.
     */
    long UNKNOWN_ROUND_TRIP = -1L;

    /**
     * Returns the reachability of a network of plain sockets: every peer is reachable directly, and the connection calls do nothing.
     *
     * @param <A> the type of the network's addresses
     * @return the shared instance
     */
    @SuppressWarnings("unchecked")
    static <A> @NotNull PeerReachability<A> direct() {
        return (PeerReachability<A>) DirectReachability.INSTANCE;
    }


    /**
     * @param peer the peer's address
     * @return whether the peer can be reached now
     */
    @NotNull Reachability getReachability(@NotNull A peer);

    /**
     * @param peer the peer's address
     * @return {@code true} if the datagrams to the peer go through a relay, {@code false} otherwise
     */
    boolean isRelayed(@NotNull A peer);

    /**
     * Returns the round trip time last measured on the connection to a peer.
     *
     * @param peer the peer's address
     * @return the round trip time in milliseconds, or {@link #UNKNOWN_ROUND_TRIP} if the network measured none to the peer
     * @implSpec {@link #UNKNOWN_ROUND_TRIP}.
     */
    default long getRoundTripMillis(@NotNull A peer) {
        return UNKNOWN_ROUND_TRIP;
    }


    /**
     * Connects a peer: the network opens what it needs to reach it. Connecting a peer again does nothing more while its connection is open or
     * opening; a peer whose connection failed or was closed gets a new one.
     *
     * @param peer the peer's address
     * @throws IllegalArgumentException if the address is the network's own
     * @throws IllegalStateException    if the network cannot hold another connection or is closed
     */
    void connect(@NotNull A peer);

    /**
     * Keeps a peer: connects it ({@link #connect}), and from then on the network opens the connection again whenever it is lost, until the peer
     * is released ({@link #release}) or disconnected. A running game keeps its participants until they depart.
     *
     * @param peer the peer's address
     * @throws IllegalStateException if the network cannot hold another connection or is closed
     */
    void keep(@NotNull A peer);

    /**
     * Releases a kept peer: the network stops opening its connection again. Releasing a peer that is not kept does nothing.
     *
     * @param peer the peer's address
     */
    void release(@NotNull A peer);

    /**
     * Disconnects a peer and closes its connection; a kept peer is released. Disconnecting a peer that is not connected does nothing.
     *
     * @param peer the peer's address
     */
    void disconnect(@NotNull A peer);
}
