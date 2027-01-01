package org.fogofwarlabs.sc4j.net.discovery;

/**
 * Lists what a {@link RoomNetwork} can do now.
 */
public enum RoomNetworkState {
    /**
     * The network is being reached; it lists no rooms and opens none yet.
     */
    CONNECTING,
    /**
     * Rooms are listed, hosted and joined.
     */
    READY,
    /**
     * The network failed or could not be opened; {@link RoomNetwork#refresh()} opens it again.
     */
    FAILED,
    /**
     * The owner closed the network.
     */
    CLOSED
}
