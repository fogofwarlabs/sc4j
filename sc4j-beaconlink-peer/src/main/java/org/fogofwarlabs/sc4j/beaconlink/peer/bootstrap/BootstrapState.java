package org.fogofwarlabs.sc4j.beaconlink.peer.bootstrap;

/**
 * Lists how far a peer got in joining the Beacon.Link network, for the status a user sees.
 */
public enum BootstrapState {
    /**
     * The peer knows no configured node and no learned peer. The user can add a node.
     */
    NO_PEERS_KNOWN,
    /**
     * The peer greets its configured nodes and learned peers and waits for the first answer.
     */
    CONNECTING,
    /**
     * At least one peer answered at its address with its key.
     */
    CONNECTED,
    /**
     * No configured node and no learned peer answered in time, or every peer the peer knew went quiet. The peer keeps greeting them.
     */
    NO_PEER_REACHABLE
}
