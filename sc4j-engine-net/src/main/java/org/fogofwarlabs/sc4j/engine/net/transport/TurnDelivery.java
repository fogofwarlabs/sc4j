package org.fogofwarlabs.sc4j.engine.net.transport;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.session.PeerTiming;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.ByteBuffer;

/**
 * Gets the local turns of a {@link DatagramLockstepTransport} to the other participants despite lost datagrams: {@link ResendDelivery} for the
 * turns of a turn-based session, {@link RedundantDelivery} for the tick-stamped inputs of a rollback session. A delivery serves one transport,
 * which it is given to at the transport's creation.
 */
public abstract sealed class TurnDelivery permits ResendDelivery, RedundantDelivery {
    private @Nullable DatagramLockstepTransport<?> transport;

    TurnDelivery() {
        this.transport = null;
    }

    /**
     * @return the transport the delivery serves
     * @throws IllegalStateException if the delivery serves no transport yet
     */
    final @NotNull DatagramLockstepTransport<?> getTransport() {
        DatagramLockstepTransport<?> served = this.transport;

        if (served == null) {
            throw Exceptions.newIllegalStateException("The turn delivery serves no transport yet.");
        }

        return served;
    }

    /**
     * @return the participants' timing the delivery measures, or {@code null} for a delivery that measures none
     */
    @Nullable PeerTiming findPeerTiming() {
        return null;
    }


    /**
     * Gives the delivery to its transport.
     *
     * @param served           the transport
     * @param participantCount the number of the transport's participants
     * @throws IllegalStateException if the delivery serves a transport already
     */
    void attach(@NotNull DatagramLockstepTransport<?> served, int participantCount) {
        if (this.transport != null) {
            throw Exceptions.newIllegalStateException("A turn delivery serves one transport.");
        }

        this.transport = served;
    }

    /**
     * Sends a participant the newest local turn.
     *
     * @param participant the index of the remaining participant
     * @param now         the time of the transport's clock
     * @throws IOException if the link cannot send
     */
    abstract void sendTurn(int participant, long now) throws IOException;

    /**
     * Sends a participant again what is due of the local turns.
     *
     * @param participant the index of the remaining participant
     * @param now         the time of the transport's clock
     * @throws IOException if the link cannot send
     */
    abstract void resend(int participant, long now) throws IOException;

    /**
     * Called when a participant acknowledged more of the local turns, before the transport forgets the turns every participant holds.
     *
     * @param participant  the index of the participant
     * @param previous     the turns it acknowledged before
     * @param acknowledged the turns it acknowledged to hold without gap, more than before
     * @param now          the time of the transport's clock
     */
    void onAcknowledged(int participant, int previous, int acknowledged, long now) {
    }

    /**
     * Takes an inputs datagram of a participant after its header. A delivery without inputs datagrams ignores it.
     *
     * @param sender   the index of the sending participant
     * @param datagram the datagram after the sender's peer number
     * @param now      the time of the transport's clock
     * @throws IOException if the link cannot send an answer
     */
    void receiveInputs(int sender, @NotNull ByteBuffer datagram, long now) throws IOException {
    }
}
