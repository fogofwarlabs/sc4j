package org.fogofwarlabs.sc4j.beaconlink.peer.bootstrap;

/**
 * Lists how far a node got in joining the Beacon.Link network, for the status a user sees.
 */
public enum BootstrapState {
    /**
     * This node knows no configured node and no learned peer. The user can add a node.
     */
    NO_NODES_KNOWN,
    /**
     * This node greets its configured nodes and learned peers and waits for the first answer.
     */
    CONNECTING,
    /**
     * At least one peer answered at its address with its key.
     */
    CONNECTED,
    /**
     * No configured node and no learned peer answered in time, or every peer this node knew went quiet. This node keeps greeting them.
     */
    NO_NODE_REACHABLE
}
