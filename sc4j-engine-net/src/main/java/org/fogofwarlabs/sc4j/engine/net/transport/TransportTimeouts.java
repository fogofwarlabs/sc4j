package org.fogofwarlabs.sc4j.engine.net.transport;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.lockstep.WaitingPeers;
import org.fogofwarlabs.sc4j.engine.lockstep.WaitingTimes;
import org.fogofwarlabs.sc4j.net.NetworkClock;
import org.jetbrains.annotations.NotNull;

/**
 * Holds the timing of a {@link DatagramLockstepTransport} in milliseconds of its {@link NetworkClock}: the resend time and the times of its
 * waiting state ({@link WaitingPeers}). The resend time is the least time a sent turn or notice waits for its acknowledgement; on a path with a
 * longer measured round trip time the transport waits longer.
 * <p>
 * {@link TransportTimeouts} is immutable.
 */
public final class TransportTimeouts {
    /**
     * The default resend time in milliseconds.
     */
    public static final long DEFAULT_RESEND_MILLIS = 100L;
    /**
     * The default timing: the default resend time and the engine default waiting times ({@link WaitingTimes#STANDARD}).
     */
    public static final @NotNull TransportTimeouts DEFAULTS = new TransportTimeouts(DEFAULT_RESEND_MILLIS, WaitingTimes.STANDARD);

    private final long resendMillis;
    private final @NotNull WaitingTimes waitingTimes;

    /**
     * Creates a {@link TransportTimeouts} instance.
     *
     * @param resendMillis the least time in milliseconds a datagram waits for its acknowledgement before it is sent again, at least {@code 1}
     * @param waitingTimes the times of the transport's waiting state
     * @throws IllegalArgumentException if the resend time is below {@code 1}
     */
    public TransportTimeouts(long resendMillis, @NotNull WaitingTimes waitingTimes) {
        if (resendMillis < 1L) {
            throw Exceptions.newIllegalArgumentException("Invalid transport timing: resend after {0} ms.", resendMillis);
        }

        this.resendMillis = resendMillis;
        this.waitingTimes = waitingTimes;
    }

    /**
     * @return the least time in milliseconds a datagram waits for its acknowledgement before it is sent again
     */
    public long getResendMillis() {
        return this.resendMillis;
    }

    /**
     * @return the times of the transport's waiting state
     */
    public @NotNull WaitingTimes getWaitingTimes() {
        return this.waitingTimes;
    }


    /**
     * @return the timing, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        return "TransportTimeouts[resend " + this.resendMillis + " ms, " + this.waitingTimes + "]";
    }
}
