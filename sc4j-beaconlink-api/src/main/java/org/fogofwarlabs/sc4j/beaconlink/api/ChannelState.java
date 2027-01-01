package org.fogofwarlabs.sc4j.beaconlink.api;

/**
 * Lists the states of a {@link ParticipantChannel}.
 */
public enum ChannelState {
    /**
     * The participants exchange their keys and addresses through the nodes and look for a path between them.
     */
    CONNECTING,
    /**
     * The channel has a path to the participant and carries datagrams.
     */
    OPEN,
    /**
     * The owner closed the channel, or it failed ({@link ParticipantChannel#findFailure()}); it carries nothing more.
     */
    CLOSED
}
