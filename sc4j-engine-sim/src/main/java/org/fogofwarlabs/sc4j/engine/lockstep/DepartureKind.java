package org.fogofwarlabs.sc4j.engine.lockstep;

/**
 * Names how a participant left a lockstep session ({@link PeerDeparture}).
 */
public enum DepartureKind {
    /**
     * The participant left by itself ({@link LockstepTransport#leave}) after its last turn.
     */
    LEFT,
    /**
     * The other participants stopped waiting for the participant's turns, after the drop timeout or by a person's choice.
     */
    DROPPED
}
