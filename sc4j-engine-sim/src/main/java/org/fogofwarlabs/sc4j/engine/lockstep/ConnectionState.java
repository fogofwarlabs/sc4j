package org.fogofwarlabs.sc4j.engine.lockstep;

/**
 * Names the state of the connection to a participant whose turns a lockstep session awaits ({@link WaitingState#getConnectionState}), which a
 * waiting dialog may show and a {@link WaitPolicy} may decide on.
 */
public enum ConnectionState {
    /**
     * A connection to the participant is open; its turns are late. Also the state of a transport that cannot tell.
     */
    CONNECTED,
    /**
     * The network is opening the connection to the participant again.
     */
    CONNECTING,
    /**
     * The network has no connection to the participant: it was not opened, failed or was closed.
     */
    DISCONNECTED
}
