package org.fogofwarlabs.sc4j.engine.net.transport;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.engine.lockstep.TurnBarrier;
import org.fogofwarlabs.sc4j.engine.session.PeerTiming;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Arrays;

/**
 * Delivers the tick-stamped inputs of a rollback session, one turn per tick, and measures the participants' timing ({@link PeerTiming}):
 * every inputs datagram repeats the oldest unacknowledged turns up to {@value #REDUNDANCY_WINDOW} (as many as fit), with the sender's tick,
 * its advantage, the times of the round trip measurement and its acknowledgement of the receiver's turns. A new turn sends the datagram at
 * once; only while no new turn goes out is it sent again after the resend interval, also to acknowledge the receiver's turns. A turn too long
 * for an inputs datagram goes out in fragments with resends as in the {@link ResendDelivery}.
 * <p>
 * The round trip time is measured from the echo of this machine's send time: the time from sending a datagram to receiving the echo of its
 * send time, less the time the other participant held the echo.
 */
public final class RedundantDelivery extends TurnDelivery implements PeerTiming {
    /**
     * The most unacknowledged turns an inputs datagram repeats.
     */
    public static final int REDUNDANCY_WINDOW = 16;

    private long @NotNull [] inputsSentTimes;
    private int @NotNull [] acknowledgementsSent;

    private int @NotNull [] remoteTicks;
    private int @NotNull [] remoteAdvantages;

    private int @NotNull [] remoteSendTimes;
    private long @NotNull [] remoteSendReceivedTimes;

    private int localTick;

    /**
     * Creates a {@link RedundantDelivery} instance for one transport.
     */
    public RedundantDelivery() {
        this.inputsSentTimes      = new long[0];
        this.acknowledgementsSent = new int[0];

        this.remoteTicks      = new int[0];
        this.remoteAdvantages = new int[0];

        this.remoteSendTimes         = new int[0];
        this.remoteSendReceivedTimes = new long[0];

        this.localTick = 0;
    }

    /**
     * Returns the latest tick a participant reported in its inputs datagrams.
     *
     * @param peer the participant
     * @return the participant's latest reported tick, or {@link #UNKNOWN_TICK} before its first report
     * @throws IllegalStateException if the peer does not take part
     */
    @Override
    public int getRemoteTick(@NotNull LockstepPeer peer) {
        return this.remoteTicks[this.requireIndex(peer)];
    }

    /**
     * Returns how many ticks a participant reported to run ahead of the local participant, as it saw the local tick: its own tick less the
     * latest local tick it received.
     *
     * @param peer the participant
     * @return the participant's reported advantage in ticks, negative if it runs behind, {@code 0} before its first report
     * @throws IllegalStateException if the peer does not take part
     */
    @Override
    public int getRemoteAdvantage(@NotNull LockstepPeer peer) {
        return this.remoteAdvantages[this.requireIndex(peer)];
    }

    /**
     * Returns the smoothed round trip time to a participant measured with the inputs datagrams.
     *
     * @param peer the participant
     * @return the round trip time in milliseconds, or {@link #UNKNOWN_ROUND_TRIP} before the first measurement
     * @throws IllegalStateException if the peer does not take part
     */
    @Override
    public long getRoundTripMillis(@NotNull LockstepPeer peer) {
        return this.getTransport().getRoundTrip(this.requireIndex(peer)).getRoundTripMillis();
    }

    /**
     * Sets the local tick the transport reports with its next inputs datagrams.
     *
     * @param tick the next tick the local participant runs
     */
    @Override
    public void setLocalTick(int tick) {
        this.localTick = tick;
    }

    /**
     * @return the delivery itself, which measures the participants' timing with its inputs datagrams
     */
    @Override
    @NotNull PeerTiming findPeerTiming() {
        return this;
    }


    /**
     * Gives the delivery to its transport and creates the participants' timing.
     *
     * @param served           the transport
     * @param participantCount the number of the transport's participants
     * @throws IllegalStateException if the delivery serves a transport already
     */
    @Override
    void attach(@NotNull DatagramLockstepTransport<?> served, int participantCount) {
        super.attach(served, participantCount);

        this.inputsSentTimes      = new long[participantCount];
        this.acknowledgementsSent = new int[participantCount];

        this.remoteTicks      = new int[participantCount];
        this.remoteAdvantages = new int[participantCount];

        this.remoteSendTimes         = new int[participantCount];
        this.remoteSendReceivedTimes = new long[participantCount];

        Arrays.fill(this.inputsSentTimes, OutgoingTurns.NEVER);
        Arrays.fill(this.remoteTicks, UNKNOWN_TICK);
        Arrays.fill(this.remoteSendTimes, TransportCodec.NO_ECHO);
    }

    /**
     * Sends a participant the inputs datagram with the newest local turn.
     *
     * @param participant the index of the remaining participant
     * @param now         the time of the transport's clock
     * @throws IOException if the link cannot send
     */
    @Override
    void sendTurn(int participant, long now) throws IOException {
        this.sendInputs(participant, now);
    }

    /**
     * Sends a participant the inputs datagram again after the resend interval while it misses local turns or is owed an acknowledgement.
     *
     * @param participant the index of the remaining participant
     * @param now         the time of the transport's clock
     * @throws IOException if the link cannot send
     */
    @Override
    void resend(int participant, long now) throws IOException {
        DatagramLockstepTransport<?> transport = this.getTransport();
        OutgoingTurns outgoing = transport.getOutgoing();
        boolean unacknowledged = outgoing.getAcknowledged(participant) < outgoing.getSent();
        boolean acknowledgementOwed = transport.getBarrier().getHeldTurns(participant) > this.acknowledgementsSent[participant];
        long sentTime = this.inputsSentTimes[participant];

        if ((unacknowledged || acknowledgementOwed) &&
            (sentTime == OutgoingTurns.NEVER || now - sentTime >= transport.getTimeouts().getResendMillis())) {
            this.sendInputs(participant, now);
        }
    }

    /**
     * Takes an inputs datagram of a participant: its timing, its acknowledgement of the local turns and the turns it carries. A departing
     * participant gets an acknowledgement of its turns, as it gets no more inputs datagrams. A dropped participant's datagram is ignored.
     *
     * @param sender   the index of the sending participant
     * @param datagram the datagram after the sender's peer number
     * @param now      the time of the transport's clock
     * @throws IOException if the link cannot send the acknowledgement
     */
    @Override
    void receiveInputs(int sender, @NotNull ByteBuffer datagram, long now) throws IOException {
        DatagramLockstepTransport<?> transport = this.getTransport();
        TurnBarrier barrier = transport.getBarrier();
        int tick = datagram.getInt();
        int advantage = datagram.getInt();
        int sendTime = datagram.getInt();
        int echoTime = datagram.getInt();
        int echoDelay = datagram.getInt();
        int held = datagram.getInt();
        int firstSequence = datagram.getInt();
        int count = Short.toUnsignedInt(datagram.getShort());

        // A participant's own turns stop at its drop.
        if (barrier.isDropped(sender) || firstSequence < 0) {
            return;
        }

        if (tick >= this.remoteTicks[sender]) {
            this.remoteTicks[sender]      = tick;
            this.remoteAdvantages[sender] = advantage;
        }

        this.remoteSendTimes[sender]         = sendTime;
        this.remoteSendReceivedTimes[sender] = now;

        if (echoTime != TransportCodec.NO_ECHO && echoDelay >= 0) {
            transport.getRoundTrip(sender).addSample((int) now - echoTime - echoDelay);
        }

        transport.acknowledge(sender, held, now);

        for (int index = 0; index < count; index++) {
            int length = Short.toUnsignedInt(datagram.getShort());
            int sequence = firstSequence + index;

            if (length > datagram.remaining()) {
                return;
            }

            if (barrier.isExpected(sender, sequence)) {
                byte[] turn = barrier.obtainTurnArray(sender, length);

                datagram.get(turn);
                barrier.addTurn(sender, sequence, turn);
            } else {
                datagram.position(datagram.position() + length);
            }
        }

        // A departing participant gets no inputs datagrams; it waits for the acknowledgement of its last turns.
        if (barrier.isDeparting(sender)) {
            transport.sendAcknowledgement(sender, sender);
        }
    }

    /**
     * Sends a participant the inputs datagram: the oldest local turns it did not acknowledge, up to the redundancy window and as many as fit,
     * with the local tick, the round trip times and the acknowledgement of its turns. A turn too long for the datagram at its front goes out in
     * fragments, when its resend is due, and the datagram carries the turns after it.
     */
    private void sendInputs(int receiver, long now) throws IOException {
        DatagramLockstepTransport<?> transport = this.getTransport();
        OutgoingTurns outgoing = transport.getOutgoing();
        int maximumLength = transport.getMaximumDatagramLength();
        int space = maximumLength - TransportCodec.INPUTS_HEADER_LENGTH;
        int first = Math.max(outgoing.getAcknowledged(receiver), outgoing.getFirst());
        long resendMillis = transport.getTimeouts().getResendMillis();

        while (first < outgoing.getSent()) {
            OutgoingTurns.Slot turn = outgoing.get(first);
            long sentTime = turn.getSentTime(receiver);

            if (turn.getLength() + TransportCodec.INPUT_LENGTH_BYTES <= space) {
                break;
            }

            if (sentTime == OutgoingTurns.NEVER || now - sentTime >= resendMillis) {
                transport.sendLocalTurn(receiver, first, now);
            }

            first++;
        }

        int count = 0;
        int length = TransportCodec.INPUTS_HEADER_LENGTH;

        while (first + count < outgoing.getSent() && count < REDUNDANCY_WINDOW) {
            int turnLength = outgoing.get(first + count).getLength() + TransportCodec.INPUT_LENGTH_BYTES;

            if (length + turnLength > maximumLength) {
                break;
            }

            length += turnLength;
            count++;
        }

        ByteBuffer datagram = transport.getCodec().begin(TransportCodec.MessageType.INPUTS);
        int remoteTick = this.remoteTicks[receiver];
        int advantage = remoteTick == UNKNOWN_TICK ? 0 : this.localTick - remoteTick;
        boolean echoed = this.remoteSendTimes[receiver] != TransportCodec.NO_ECHO;
        int heldTurns = transport.getBarrier().getHeldTurns(receiver);

        datagram.putInt(this.localTick).putInt(advantage).putInt((int) now).putInt(echoed ? this.remoteSendTimes[receiver] : TransportCodec.NO_ECHO)
                .putInt(echoed ? (int) (now - this.remoteSendReceivedTimes[receiver]) : 0).putInt(heldTurns).putInt(first).putShort((short) count);

        for (int index = 0; index < count; index++) {
            OutgoingTurns.Slot turn = outgoing.get(first + index);

            datagram.putShort((short) turn.getLength()).put(turn.getBytes(), 0, turn.getLength());
        }

        transport.send(datagram.flip(), receiver);

        this.inputsSentTimes[receiver]      = now;
        this.acknowledgementsSent[receiver] = heldTurns;
    }

    private int requireIndex(@NotNull LockstepPeer peer) {
        int index = this.getTransport().getBarrier().indexOf(peer);

        if (index < 0) {
            throw Exceptions.newIllegalStateException("{0} does not take part in the lockstep session.", peer);
        }

        return index;
    }
}
