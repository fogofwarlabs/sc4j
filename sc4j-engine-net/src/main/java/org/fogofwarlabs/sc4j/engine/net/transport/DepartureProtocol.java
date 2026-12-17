package org.fogofwarlabs.sc4j.engine.net.transport;

import org.fogofwarlabs.sc4j.engine.lockstep.DepartureReason;
import org.jetbrains.annotations.NotNull;

import java.util.Arrays;

/**
 * Holds the local participant's departure from a {@link DatagramLockstepTransport}: once it left, its departure notice goes to every
 * participant that may still await it again every resend interval until each acknowledged it.
 */
final class DepartureProtocol {
    private final boolean @NotNull [] acknowledged;
    private final long @NotNull [] sentTimes;

    private boolean left;
    private @NotNull DepartureReason reason;

    DepartureProtocol(int participantCount) {
        this.acknowledged = new boolean[participantCount];
        this.sentTimes    = new long[participantCount];

        this.left   = false;
        this.reason = DepartureReason.NONE;

        Arrays.fill(this.sentTimes, OutgoingTurns.NEVER);
    }

    /**
     * @return {@code true} if the local participant left, {@code false} otherwise
     */
    boolean isLeft() {
        return this.left;
    }

    /**
     * @return the departure reason of the local participant's leave
     */
    @NotNull DepartureReason getReason() {
        return this.reason;
    }

    /**
     * @param participant the index of a participant
     * @return {@code true} if the participant acknowledged the departure notice, {@code false} otherwise
     */
    boolean isAcknowledged(int participant) {
        return this.acknowledged[participant];
    }

    /**
     * Returns whether the departure notice is due to a participant.
     *
     * @param participant  the index of a participant
     * @param now          the time of the transport's clock
     * @param resendMillis the resend interval
     * @return {@code true} if the local participant left, the participant did not acknowledge the notice and the resend interval passed since it last went out, {@code false} otherwise
     */
    boolean isDue(int participant, long now, long resendMillis) {
        long sentTime = this.sentTimes[participant];

        return this.left && !this.acknowledged[participant] && (sentTime == OutgoingTurns.NEVER || now - sentTime >= resendMillis);
    }


    void leave(@NotNull DepartureReason reason) {
        this.left   = true;
        this.reason = reason;
    }

    void markSent(int participant, long now) {
        this.sentTimes[participant] = now;
    }

    void acknowledge(int participant) {
        this.acknowledged[participant] = true;
    }
}
