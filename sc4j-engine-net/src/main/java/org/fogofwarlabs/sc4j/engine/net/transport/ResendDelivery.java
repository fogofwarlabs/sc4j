package org.fogofwarlabs.sc4j.engine.net.transport;

import org.fogofwarlabs.sc4j.net.reliable.RoundTripEstimator;

import java.io.IOException;

/**
 * Delivers the local turns of a turn-based session: each turn is cut into fragments that fit one datagram of the link and goes to every
 * remaining participant once; the receiver reassembles it and answers with an acknowledgement, and the sender sends every unacknowledged
 * turn again once the retransmission timeout of the participant's measured round trip expired, at least after the resend interval of the
 * transport's {@link TransportTimeouts} and at most {@value DatagramLockstepTransport#MAXIMUM_RESEND_FACTOR} times it. An acknowledgement of
 * exactly one more turn, sent once, gives a round trip sample.
 */
public final class ResendDelivery extends TurnDelivery {
    /**
     * Creates a {@link ResendDelivery} instance for one transport.
     */
    public ResendDelivery() {
    }


    /**
     * Sends a participant the newest local turn in fragments.
     *
     * @param participant the index of the remaining participant
     * @param now         the time of the transport's clock
     * @throws IOException if the link cannot send
     */
    @Override
    void sendTurn(int participant, long now) throws IOException {
        DatagramLockstepTransport<?> transport = this.getTransport();

        transport.sendLocalTurn(participant, transport.getOutgoing().getSent() - 1, now);
    }

    /**
     * Sends a participant again every local turn it did not acknowledge whose retransmission timeout expired.
     *
     * @param participant the index of the remaining participant
     * @param now         the time of the transport's clock
     * @throws IOException if the link cannot send
     */
    @Override
    void resend(int participant, long now) throws IOException {
        DatagramLockstepTransport<?> transport = this.getTransport();
        OutgoingTurns outgoing = transport.getOutgoing();
        long timeoutMillis = transport.getRoundTrip(participant).getTimeoutMillis();

        for (int sequence = Math.max(outgoing.getAcknowledged(participant), outgoing.getFirst()); sequence < outgoing.getSent(); sequence++) {
            long sentTime = outgoing.get(sequence).getSentTime(participant);

            if (sentTime == OutgoingTurns.NEVER || now - sentTime >= timeoutMillis) {
                transport.sendLocalTurn(participant, sequence, now);
            }
        }
    }

    /**
     * Called when a participant acknowledged more of the local turns, before the transport forgets the turns every participant holds.
     * <p>
     * Takes a round trip sample from an acknowledgement of exactly one more turn that was sent only once: a turn that waited behind a missing
     * one, or one sent again, gives no sample.
     *
     * @param participant  the index of the participant
     * @param previous     the turns it acknowledged before
     * @param acknowledged the turns it acknowledged to hold without gap, more than before
     * @param now          the time of the transport's clock
     */
    @Override
    void onAcknowledged(int participant, int previous, int acknowledged, long now) {
        DatagramLockstepTransport<?> transport = this.getTransport();
        OutgoingTurns.Slot slot = transport.getOutgoing().get(acknowledged - 1);
        long sentTime = slot.getSentTime(participant);
        RoundTripEstimator roundTrip = transport.getRoundTrip(participant);

        if (acknowledged - previous == 1 && sentTime != OutgoingTurns.NEVER && !slot.isResent(participant)) {
            roundTrip.addSample(now - sentTime);
        }
    }
}
