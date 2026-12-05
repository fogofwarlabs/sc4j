package org.fogofwarlabs.sc4j.net;

/**
 * Names whether a peer of a {@link GameNetwork} can be reached ({@link PeerReachability#getReachability}).
 */
public enum Reachability {
    /**
     * The network is opening the connection to the peer; datagrams to it are lost meanwhile.
     */
    CONNECTING,
    /**
     * The peer can be reached.
     */
    REACHABLE,
    /**
     * The peer cannot be reached: it is not connected, or its connection failed or was closed.
     */
    UNREACHABLE
}
