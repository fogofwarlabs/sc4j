package org.fogofwarlabs.sc4j.engine.lockstep;

/**
 * Names the state of the connection to a participant whose turns a lockstep session awaits ({@link WaitingState#getConnectionState}).
 */
public enum ConnectionState {
    /**
     * A connection to the participant is open, or the transport cannot tell.
     */
    CONNECTED,
    /**
     * The network is opening the connection to the participant again.
     */
    CONNECTING,
    /**
     * The network has no connection to the participant.
     */
    DISCONNECTED
}
