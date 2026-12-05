package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.jetbrains.annotations.NotNull;

/**
 * Reports the timing of the other participants of a tick-stamped session, for balancing the machines' speed and choosing the input delay: a
 * transport carries the local tick ({@link #setLocalTick}) to the others and reports theirs ({@link #getRemoteTick},
 * {@link #getRemoteAdvantage}) with the round trip time ({@link #getRoundTripMillis}).
 * <p>
 * Determinism contract: the timing values depend on the network and only steer when a machine runs a tick, never what a tick holds.
 */
public interface PeerTiming {
    /**
     * The value of a remote tick that the transport does not know yet.
     */
    int UNKNOWN_TICK = -1;
    /**
     * The value of a round trip time that the transport did not measure yet.
     */
    long UNKNOWN_ROUND_TRIP = -1L;

    /**
     * Sets the local tick the transport reports to the other participants with its next inputs.
     *
     * @param tick the next tick the local participant runs
     */
    void setLocalTick(int tick);

    /**
     * Returns the latest tick a participant reported.
     *
     * @param peer the participant
     * @return the participant's latest reported tick, or {@link #UNKNOWN_TICK} before its first report
     */
    int getRemoteTick(@NotNull LockstepPeer peer);

    /**
     * Returns how many ticks a participant reported to run ahead of the local participant, as it saw the local tick: its own tick less the
     * latest local tick it received.
     *
     * @param peer the participant
     * @return the participant's reported advantage in ticks, negative if it runs behind, {@code 0} before its first report
     */
    int getRemoteAdvantage(@NotNull LockstepPeer peer);

    /**
     * Returns the measured round trip time to a participant.
     *
     * @param peer the participant
     * @return the round trip time in milliseconds, {@link #UNKNOWN_ROUND_TRIP} before the first measurement
     */
    long getRoundTripMillis(@NotNull LockstepPeer peer);
}
