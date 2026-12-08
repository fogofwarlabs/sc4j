package org.fogofwarlabs.sc4j.engine.net.transport;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.lockstep.*;
import org.fogofwarlabs.sc4j.engine.session.PeerTiming;
import org.fogofwarlabs.sc4j.engine.session.TickInputTransport;
import org.fogofwarlabs.sc4j.net.DatagramLink;
import org.fogofwarlabs.sc4j.net.NetworkClock;
import org.fogofwarlabs.sc4j.net.PeerReachability;
import org.fogofwarlabs.sc4j.net.reliable.RoundTripEstimator;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.BufferUnderflowException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

/**
 * Carries the turns of a lockstep session in datagrams between the participants, over the {@link DatagramLink} of a network: the engine's
 * {@link NetworkTransport} and {@link TickInputTransport}, one routine for every network the engine plays on (the network supplies the link and
 * the reachability of the participants). It is composed of the transport-independent {@link TurnBarrier} (the all-turns barrier with
 * departures, waiting and the drop agreement), a {@link TurnDelivery} that gets the local turns through lost datagrams
 * ({@link ResendDelivery} for turn-based sessions, {@link RedundantDelivery} with {@link PeerTiming} for tick-stamped inputs), the fragments of
 * long turns, the departure protocol and the wire codec. Every turn gets a sequence number per participant and goes to every other
 * participant; a receiver acknowledges what it holds without gap. Lost, duplicated and reordered datagrams therefore change only when a turn
 * arrives, never which turns a receive returns.
 * <p>
 * A participant that leaves ({@link #leave}) sends a departure notice with the number of turns it sent to every participant that may still
 * await it: the remaining ones and the ones that left without their departure reported here, so that participants that leave at the same
 * time learn of each other. It keeps answering through {@link #poll()} until every remaining participant acknowledged its turns and its
 * notice ({@link #isDepartureComplete()}). A participant that takes a departure notice answers with its acknowledgement and the one of the
 * sender's turns it holds. The transport keeps every other participant reachable ({@link PeerReachability#keep}) until it reports its
 * departure, and releases all of them once it reports the local participant's drop. Its waiting state ({@link #getWaitingState()}) tells the
 * state of the connection to an awaited participant from the network's reachability of its address. Its waiting times are the timing's
 * ({@link TransportTimeouts#getWaitingTimes()}).
 * <p>
 * Wire format, big-endian. Every datagram starts with the header: {@link #MAGIC} (two bytes), {@link #PROTOCOL_VERSION} (one byte), the
 * message type (one byte), the session id (four bytes) and the sender's peer number (two bytes). A datagram of another session, of an unknown
 * sender or from another address than the sender's on the link is ignored. The messages:
 * <ul>
 *     <li>turn (1): the owner's peer number (two bytes; the sender's own, or a dropped participant's in a relay), the turn's sequence number
 *     (four), the fragment index (two), the fragment count (two) and the fragment's bytes (the rest);</li>
 *     <li>acknowledgement (2): the owner's peer number (two bytes) and the number of the owner's turns the sender holds without gap (four);</li>
 *     <li>departure (3): the code of the departure reason (four bytes) and the number of turns the sender sent before it (four);</li>
 *     <li>departure acknowledgement (4): no body;</li>
 *     <li>drop report (5): the dropped participant's peer number (two bytes), the number of its turns the sender holds without gap (four),
 *     the sender's drop count (four), the agreed last turn count ({@code -1} while not agreed, four), the departure kind the sender knows
 *     ({@code 0} dropped, {@code 1} left; one byte) and its reason (four), the number of participants in the sender's departed set (two) and
 *     their peer numbers (two each);</li>
 *     <li>inputs (6): the sender's tick (four bytes), its advantage over the receiver (its tick less the receiver's latest tick it received;
 *     four), its clock's time in milliseconds (four), the latest such time it received from the receiver ({@code -1} for none; four) and the
 *     milliseconds since it received it (four), the number of the receiver's turns it holds without gap (four), the sequence number of the
 *     first carried turn (four), the number of carried turns (two) and for each turn its length (two) and its bytes.</li>
 * </ul>
 * On a network that does not authenticate its datagrams itself, the lobby's start gives the transport a link that adds the room key tag after
 * these bytes ({@link org.fogofwarlabs.sc4j.net.AuthenticatedDatagramLink}); the transport does not see it.
 * <p>
 * The transport is not thread-safe and never blocks: the client calls it from its update loop; {@link #poll()} answers the other participants
 * between turn steps. Sending and receiving reuse the transport's buffers and the barrier's turn arrays.
 *
 * @param <A> the type of the participants' addresses on the link
 */
public final class DatagramLockstepTransport<A> implements NetworkTransport {
    /**
     * The first two bytes of every datagram of the transport.
     */
    public static final int MAGIC = 0x5334;
    /**
     * The protocol version of the transport's datagrams.
     */
    public static final int PROTOCOL_VERSION = 1;
    /**
     * The largest retransmission timeout of a turn as a multiple of the resend interval.
     */
    public static final int MAXIMUM_RESEND_FACTOR = 4;

    /**
     * Carries the barrier's drop reports and relays in the transport's datagrams.
     */
    private final class Messenger implements DropMessenger {
        /**
         * Sends a drop report datagram.
         *
         * @param receiver the index of the receiving participant
         * @param dropped  the index of the dropped participant
         * @param report   the report, valid only during the call
         */
        @Override
        public void sendDropReport(int receiver, int dropped, @NotNull DropReport report) {
            DatagramLockstepTransport<A> transport = DatagramLockstepTransport.this;

            try {
                transport.send(transport.codec.writeDropReport(dropped, report), receiver);
            } catch (IOException exception) {
                throw Exceptions.newUncheckedIOException(exception);
            }
        }

        /**
         * Relays one turn of a dropped participant that the receiver misses, in fragments.
         *
         * @param receiver the index of the receiving participant
         * @param owner    the index of the dropped participant
         * @param sequence the sequence number of the turn
         * @param turn     the turn bytes, valid only during the call
         */
        @Override
        public void relayTurn(int receiver, int owner, int sequence, byte @NotNull [] turn) {
            try {
                DatagramLockstepTransport.this.sendFragments(receiver, owner, sequence, turn, turn.length);
            } catch (IOException exception) {
                throw Exceptions.newUncheckedIOException(exception);
            }
        }
    }


    private final @NotNull DatagramLink<A> link;
    private final @NotNull PeerReachability<A> reachability;
    private final @NotNull NetworkClock clock;
    private final @NotNull TransportTimeouts timeouts;
    private final @NotNull TurnDelivery delivery;

    private final @NotNull List<@NotNull A> addresses;
    private final int localIndex;

    private final int fragmentLength;
    private final @NotNull TransportCodec codec;

    private final @NotNull TurnBarrier barrier;
    private final @NotNull OutgoingTurns outgoing;
    private final @NotNull TurnFragments fragments;
    private final @NotNull DepartureProtocol departure;

    private final @NotNull RoundTripEstimator @NotNull [] roundTrips;
    private final boolean @NotNull [] released;

    private final @NotNull DropReport receivedReport;
    private final @NotNull ByteBuffer receiveBuffer;

    /**
     * Creates a {@link DatagramLockstepTransport} instance before the first turn and keeps every other participant reachable.
     * <p>
     * The participants must not be empty, must name each participant once with a peer number up to {@code 0xFFFF} and must include the local
     * participant.
     *
     * @param link         this machine's link of the network's game port, which the caller closes after the session
     * @param reachability the reachability of the network's peers
     * @param clock        the clock of the resends and timeouts
     * @param timeouts     the timing
     * @param delivery     how the local turns get through lost datagrams, a new delivery the transport takes
     * @param sessionId    the id of the session, the same on every machine (the lobby's), which tells its datagrams from others
     * @param participants every participant in execution order with its address on the link, the local one included; copied
     * @param localPeer    the local participant, one of the participants
     * @throws IllegalArgumentException if the participants break these rules or a datagram of the link cannot hold every message
     * @throws IllegalStateException    if the delivery serves another transport or the network cannot keep a participant reachable
     */
    public DatagramLockstepTransport(@NotNull DatagramLink<A> link, @NotNull PeerReachability<A> reachability,
                                     @NotNull NetworkClock clock, @NotNull TransportTimeouts timeouts, @NotNull TurnDelivery delivery,
                                     int sessionId, @NotNull List<@NotNull PeerRoute<A>> participants, @NotNull LockstepPeer localPeer) {
        int count = participants.size();
        int maximumLength = link.getMaximumDatagramLength();
        List<LockstepPeer> peers = new ArrayList<>(count);
        List<A> routes = new ArrayList<>(count);
        int[] numbers = new int[count];
        int local = -1;

        if (maximumLength < Math.max(TransportCodec.DROP_REPORT_LENGTH + Short.BYTES * count, TransportCodec.INPUTS_HEADER_LENGTH + Short.BYTES)) {
            throw Exceptions.newIllegalArgumentException("A datagram of {0} bytes cannot hold every message of the lockstep transport.",
                                                         maximumLength);
        }

        for (int index = 0; index < count; index++) {
            PeerRoute<A> route = participants.get(index);
            LockstepPeer peer = route.getPeer();

            if (peer.getNumber() > TransportCodec.MAXIMUM_WIRE_NUMBER) {
                throw Exceptions.newIllegalArgumentException("{0} has no peer number of the lockstep transport.", peer);
            }

            peers.add(peer);
            routes.add(route.getAddress());
            numbers[index] = peer.getNumber();

            if (peer == localPeer) {
                local = index;
            }
        }

        this.link         = link;
        this.reachability = reachability;
        this.clock        = clock;
        this.timeouts     = timeouts;
        this.delivery     = delivery;

        this.addresses  = List.copyOf(routes);
        this.localIndex = local;

        this.fragmentLength = maximumLength - TransportCodec.TURN_HEADER_LENGTH;
        this.codec          = new TransportCodec(sessionId, numbers, local, maximumLength);

        this.barrier   = new TurnBarrier(peers, localPeer, new WaitingPeers(timeouts.getWaitingTimes(), this::findConnectionState),
                                         timeouts.getResendMillis(), new Messenger());
        this.outgoing  = new OutgoingTurns(count);
        this.fragments = new TurnFragments(count);
        this.departure = new DepartureProtocol(count);

        this.roundTrips = new RoundTripEstimator[count];
        this.released   = new boolean[count];

        this.receivedReport = new DropReport();
        this.receiveBuffer  = ByteBuffer.allocate(maximumLength);

        long maximumResendMillis = timeouts.getResendMillis() * MAXIMUM_RESEND_FACTOR;

        for (int index = 0; index < count; index++) {
            this.roundTrips[index] = new RoundTripEstimator(timeouts.getResendMillis(), timeouts.getResendMillis(), maximumResendMillis);
        }

        delivery.attach(this, count);

        for (int index = 0; index < count; index++) {
            if (index != local) {
                reachability.keep(this.addresses.get(index));
            }
        }
    }

    /**
     * @return the local participant
     */
    public @NotNull LockstepPeer getLocalPeer() {
        return this.barrier.getPeers().get(this.localIndex);
    }

    /**
     * @return how the local turns get through lost datagrams
     */
    public @NotNull TurnDelivery getDelivery() {
        return this.delivery;
    }

    /**
     * @return every participant in execution order, the local one included
     */
    @Override
    public @NotNull List<@NotNull LockstepPeer> getPeers() {
        return this.barrier.getPeers();
    }

    /**
     * @return the local turns sent and not yet received back
     */
    @Override
    public int getTurnsInTransit() {
        return this.outgoing.getSent() - this.barrier.getReceived();
    }

    /**
     * Returns how many turns of a participant the transport holds without gap from its first one: none past the agreed last turn of a
     * departed participant.
     *
     * @param peer the participant
     * @return the count of the participant's turns held without gap, the local participant's sent turns for itself
     * @throws IllegalStateException if the peer does not take part
     */
    @Override
    public int getHeldTurns(@NotNull LockstepPeer peer) {
        return this.barrier.getReadableTurns(this.requireIndex(peer));
    }

    /**
     * Returns a held turn of a participant without taking it: the receive still takes it at its step.
     *
     * @param peer the participant
     * @param tick the sequence number of the turn, the tick of a tick-stamped input
     * @return the turn bytes, without copying, or {@code null} if the transport does not hold it (not arrived yet, or forgotten after its receive)
     * @throws IllegalStateException if the peer does not take part
     */
    @Override
    public byte @Nullable [] peekTurn(@NotNull LockstepPeer peer, int tick) {
        return this.barrier.peekTurn(this.requireIndex(peer), tick);
    }

    /**
     * @return the timing the delivery measures with its inputs datagrams ({@link RedundantDelivery}), or {@code null} for a delivery that measures none
     */
    @Override
    public @Nullable PeerTiming getPeerTiming() {
        return this.delivery.getPeerTiming();
    }

    /**
     * @return the waiting state of the all-turns barrier (the awaited and overdue participants, their connection states and the countdown)
     */
    @Override
    public @NotNull WaitingPeers getWaitingState() {
        return this.barrier.getWaitingState();
    }

    /**
     * @return {@code true} if the other participants dropped the local one, {@code false} otherwise
     */
    public boolean isLocalDropped() {
        return this.barrier.isLocalDropped();
    }

    /**
     * @return the local participant's departure once the session ended for it ({@link DepartureKind#LEFT} after its own leave, {@link DepartureKind#DROPPED} once the others dropped it), or {@code null} while it takes part
     */
    @Override
    public @Nullable PeerDeparture getLocalDeparture() {
        return this.barrier.getLocalDeparture();
    }

    /**
     * @return {@code true} if the local participant left and every other participant acknowledged its turns and its departure notice, {@code false} otherwise
     */
    @Override
    public boolean isDepartureComplete() {
        if (!this.departure.isLeft()) {
            return false;
        }

        for (int index = 0; index < this.addresses.size(); index++) {
            if (this.isRemaining(index) &&
                (this.outgoing.getAcknowledged(index) < this.outgoing.getSent() || !this.departure.isAcknowledged(index))) {
                return false;
            }
        }

        return true;
    }


    /**
     * Sends the local participant's next turn. The transport copies the bytes; the caller may reuse the array.
     *
     * @param turn the turn bytes
     * @throws IllegalStateException        if the local participant left
     * @throws IllegalArgumentException     if the turn needs more than {@code 0xFFFF} datagrams
     * @throws java.io.UncheckedIOException if the link cannot send
     */
    @Override
    public void sendTurn(byte @NotNull [] turn) {
        this.requireJoined();

        if (TurnFragments.countFragments(turn.length, this.fragmentLength) > TransportCodec.MAXIMUM_WIRE_NUMBER) {
            throw Exceptions.newIllegalArgumentException("A turn of {0} bytes does not fit the lockstep transport.", turn.length);
        }

        long now = this.clock.getMillis();

        this.outgoing.add(turn, turn.length);
        this.barrier.addLocalTurn(turn, turn.length);

        try {
            for (int index = 0; index < this.addresses.size(); index++) {
                if (this.isRemaining(index)) {
                    this.delivery.sendTurn(index, now);
                }
            }
        } catch (IOException exception) {
            throw Exceptions.newUncheckedIOException(exception);
        }
    }

    /**
     * Takes the next turn of every participant once all of them arrived: it first handles the waiting datagrams and resends what is
     * unacknowledged ({@link #poll()}). A receive that misses a turn updates the waiting state with the awaited participants and drops the
     * ones that are due; once the local participant was dropped, every receive misses.
     *
     * @return the participants' turns in execution order, a list and turns the transport reuses at its next receive, or {@code null} while a participant's turn is missing
     * @throws IllegalStateException        if the local participant left
     * @throws java.io.UncheckedIOException if the link cannot receive or send
     */
    @Override
    public @Nullable List<@NotNull PeerTurn> receiveTurns() {
        this.requireJoined();
        this.poll();

        List<PeerTurn> turns = this.barrier.receive(this.clock.getMillis());

        this.releaseDeparted();

        return turns;
    }

    /**
     * Takes the departures of the participants that the receives since the previous call no longer waited for: a departure is reported at
     * the first receive without a turn of the participant, on every machine the same turn step. The local participant's own departure is
     * reported once the others dropped it.
     *
     * @return the departures in the order of the receives, the participants' execution order within one receive; empty if there is none
     */
    @Override
    public @NotNull List<@NotNull PeerDeparture> takeDepartures() {
        return this.barrier.takeDepartures();
    }

    /**
     * Handles the waiting datagrams (stores turns, answers with acknowledgements, takes acknowledgements, departure notices and drop reports)
     * and sends again every turn and departure notice whose acknowledgement is overdue, the drop reports and the relays of dropped
     * participants' turns. The receive polls itself; a participant that left polls until its departure is complete.
     *
     * @throws java.io.UncheckedIOException if the link cannot receive or send
     */
    @Override
    public void poll() {
        try {
            this.receiveDatagrams();
            this.resend(this.clock.getMillis());
        } catch (IOException exception) {
            throw Exceptions.newUncheckedIOException(exception);
        }
    }

    /**
     * Leaves the session: the other participants take the local participant's departure ({@link #takeDepartures()}) once they received every
     * turn sent before it. The departure notice also goes to the participants that left without their departure reported here. The transport
     * then sends and receives no more turns; {@link #poll()} keeps answering until {@link #isDepartureComplete()}.
     *
     * @param reason the departure reason
     * @throws java.io.UncheckedIOException if the link cannot send
     */
    @Override
    public void leave(@NotNull DepartureReason reason) {
        if (this.departure.isLeft()) {
            return;
        }

        long now = this.clock.getMillis();

        this.departure.leave(reason);
        this.barrier.leave(reason);

        try {
            for (int index = 0; index < this.addresses.size(); index++) {
                if (this.isAwaitingDeparture(index)) {
                    this.sendDeparture(index, now);
                }
            }
        } catch (IOException exception) {
            throw Exceptions.newUncheckedIOException(exception);
        }
    }

    @NotNull TransportTimeouts getTimeouts() {
        return this.timeouts;
    }

    @NotNull TransportCodec getCodec() {
        return this.codec;
    }

    @NotNull TurnBarrier getBarrier() {
        return this.barrier;
    }

    @NotNull OutgoingTurns getOutgoing() {
        return this.outgoing;
    }

    @NotNull RoundTripEstimator getRoundTrip(int participant) {
        return this.roundTrips[participant];
    }

    int getMaximumDatagramLength() {
        return this.link.getMaximumDatagramLength();
    }

    /**
     * Sends a datagram to a participant.
     *
     * @param datagram the datagram, read from its position to its limit
     * @param receiver the index of the participant
     * @throws IOException if the link cannot send
     */
    void send(@NotNull ByteBuffer datagram, int receiver) throws IOException {
        this.link.send(datagram, this.addresses.get(receiver));
    }

    /**
     * Sends a participant a local turn in fragments and notes when it went out.
     *
     * @param receiver the index of the participant
     * @param sequence the sequence number of the turn, still held
     * @param now      the time of the transport's clock
     * @throws IOException if the link cannot send
     */
    void sendLocalTurn(int receiver, int sequence, long now) throws IOException {
        OutgoingTurns.Slot turn = this.outgoing.get(sequence);

        this.sendFragments(receiver, this.localIndex, sequence, turn.getBytes(), turn.getLength());
        turn.markSent(receiver, now);
    }

    /**
     * Sends a participant the acknowledgement of an owner's turns this machine holds without gap.
     *
     * @param receiver the index of the participant
     * @param owner    the index of the owner of the turns
     * @throws IOException if the link cannot send
     */
    void sendAcknowledgement(int receiver, int owner) throws IOException {
        ByteBuffer datagram = this.codec.begin(TransportCodec.MessageType.ACKNOWLEDGEMENT);

        datagram.putShort((short) this.codec.getNumber(owner)).putInt(this.barrier.getHeldTurns(owner));
        this.send(datagram.flip(), receiver);
    }

    /**
     * Takes a participant's acknowledgement of the local turns and forgets the turns every remaining participant acknowledged.
     *
     * @param sender the index of the participant
     * @param held   the local turns it holds without gap
     * @param now    the time of the transport's clock
     */
    void acknowledge(int sender, int held, long now) {
        int acknowledged = Math.min(held, this.outgoing.getSent());

        if (acknowledged <= this.outgoing.getAcknowledged(sender)) {
            return;
        }

        this.delivery.onAcknowledged(sender, this.outgoing.getAcknowledged(sender), acknowledged, now);
        this.outgoing.setAcknowledged(sender, acknowledged);

        int acknowledgedByAll = this.outgoing.getSent();

        for (int index = 0; index < this.addresses.size(); index++) {
            if (this.isRemaining(index)) {
                acknowledgedByAll = Math.min(acknowledgedByAll, this.outgoing.getAcknowledged(index));
            }
        }

        this.outgoing.forget(acknowledgedByAll);
    }

    /**
     * @param index the index of a participant
     * @return {@code true} if the participant is not the local one and has not departed at this machine, {@code false} otherwise
     */
    private boolean isRemaining(int index) {
        return index != this.localIndex && !this.barrier.isDeparting(index);
    }

    /**
     * @param index the index of a participant
     * @return {@code true} if the participant may still await the local departure: it is not the local one, this machine did not drop it and did not report its departure, {@code false} otherwise
     */
    private boolean isAwaitingDeparture(int index) {
        return index != this.localIndex && !this.barrier.isDropped(index) && !this.barrier.isDepartureReported(index);
    }

    /**
     * Finds the state of the connection to a participant: the network's reachability of its address, {@link ConnectionState#CONNECTED} for the
     * local participant and a participant that takes no part.
     */
    private @NotNull ConnectionState findConnectionState(@NotNull LockstepPeer peer) {
        int index = this.barrier.indexOf(peer);

        if (index < 0 || index == this.localIndex) {
            return ConnectionState.CONNECTED;
        }

        return switch (this.reachability.getReachability(this.addresses.get(index))) {
            case CONNECTING -> ConnectionState.CONNECTING;
            case REACHABLE -> ConnectionState.CONNECTED;
            case UNREACHABLE -> ConnectionState.DISCONNECTED;
        };
    }

    private void requireJoined() {
        if (this.departure.isLeft()) {
            throw Exceptions.newIllegalStateException("{0} left the lockstep session.", this.getLocalPeer());
        }
    }

    private int requireIndex(@NotNull LockstepPeer peer) {
        int index = this.barrier.indexOf(peer);

        if (index < 0) {
            throw Exceptions.newIllegalStateException("{0} does not take part in the lockstep session.", peer);
        }

        return index;
    }

    /**
     * Releases every participant whose departure a receive reported, or every participant once the local participant's drop was reported.
     */
    private void releaseDeparted() {
        for (int index = 0; index < this.addresses.size(); index++) {
            if (this.released[index] || !this.barrier.isDepartureReported(index)) {
                continue;
            }

            this.released[index] = true;

            if (index == this.localIndex) {
                for (int other = 0; other < this.addresses.size(); other++) {
                    if (other != this.localIndex) {
                        this.reachability.release(this.addresses.get(other));
                    }
                }
            } else {
                this.reachability.release(this.addresses.get(index));
            }
        }
    }

    private void sendFragments(int receiver, int owner, int sequence, byte @NotNull [] turn, int length) throws IOException {
        int fragmentCount = TurnFragments.countFragments(length, this.fragmentLength);

        for (int fragment = 0; fragment < fragmentCount; fragment++) {
            int offset = fragment * this.fragmentLength;
            ByteBuffer datagram = this.codec.begin(TransportCodec.MessageType.TURN);

            datagram.putShort((short) this.codec.getNumber(owner)).putInt(sequence).putShort((short) fragment).putShort((short) fragmentCount);
            datagram.put(turn, offset, Math.min(this.fragmentLength, length - offset));
            this.send(datagram.flip(), receiver);
        }
    }

    private void sendDeparture(int receiver, long now) throws IOException {
        ByteBuffer datagram = this.codec.begin(TransportCodec.MessageType.DEPARTURE);

        datagram.putInt(this.departure.getReason().getCode()).putInt(this.outgoing.getSent());
        this.send(datagram.flip(), receiver);
        this.departure.markSent(receiver, now);
    }

    private void receiveDatagrams() throws IOException {
        while (true) {
            ByteBuffer buffer = this.receiveBuffer.clear();
            A source = this.link.receive(buffer);

            if (source == null) {
                return;
            }

            buffer.flip();

            try {
                this.handleDatagram(source, buffer);
            } catch (BufferUnderflowException exception) {
                // A datagram shorter than its message is ignored like any other foreign datagram.
            }
        }
    }

    private void handleDatagram(@NotNull A source, @NotNull ByteBuffer datagram) throws IOException {
        TransportCodec.MessageType type = this.codec.readType(datagram);

        if (type == null) {
            return;
        }

        int sender = this.codec.findIndex(Short.toUnsignedInt(datagram.getShort()));
        long now = this.clock.getMillis();

        if (sender < 0 || sender == this.localIndex || !this.addresses.get(sender).equals(source)) {
            return;
        }

        switch (type) {
            case TURN -> this.handleTurn(sender, datagram);
            case ACKNOWLEDGEMENT -> this.handleAcknowledgement(sender, datagram, now);
            case DEPARTURE -> this.handleDeparture(sender, datagram, now);
            case DEPARTURE_ACKNOWLEDGEMENT -> this.departure.acknowledge(sender);
            case DROP_REPORT -> this.handleDropReport(sender, datagram, now);
            case INPUTS -> this.delivery.receiveInputs(sender, datagram, now);
        }
    }

    private void handleTurn(int sender, @NotNull ByteBuffer datagram) throws IOException {
        int owner = this.codec.findIndex(Short.toUnsignedInt(datagram.getShort()));
        int sequence = datagram.getInt();
        int fragment = Short.toUnsignedInt(datagram.getShort());
        int fragmentCount = Short.toUnsignedInt(datagram.getShort());

        // A participant's own turns stop at its drop; a dropped participant's turns come only as relays of the remaining others.
        if (owner < 0 || !this.barrier.acceptsTurn(sender, owner) || fragment >= fragmentCount || sequence < 0) {
            return;
        }

        if (this.barrier.isExpected(owner, sequence)) {
            this.fragments.add(this.barrier, owner, sequence, fragment, fragmentCount, datagram);
        }

        this.sendAcknowledgement(sender, owner);
    }

    private void handleAcknowledgement(int sender, @NotNull ByteBuffer datagram, long now) {
        int owner = Short.toUnsignedInt(datagram.getShort());
        int held = datagram.getInt();

        if (owner == this.codec.getNumber(this.localIndex)) {
            this.acknowledge(sender, held, now);
        }
    }

    private void handleDeparture(int sender, @NotNull ByteBuffer datagram, long now) throws IOException {
        DepartureReason reason = DepartureReason.of(datagram.getInt());
        int departureTurns = datagram.getInt();

        this.barrier.takeDepartureNotice(sender, reason, departureTurns, now);
        this.send(this.codec.begin(TransportCodec.MessageType.DEPARTURE_ACKNOWLEDGEMENT).flip(), sender);
        this.sendAcknowledgement(sender, sender);
    }

    private void handleDropReport(int sender, @NotNull ByteBuffer datagram, long now) {
        int dropped = this.codec.readDropReport(datagram, this.receivedReport);

        if (dropped >= 0) {
            this.barrier.takeDropReport(sender, dropped, this.receivedReport, now);
        }
    }

    private void resend(long now) throws IOException {
        long resendMillis = this.timeouts.getResendMillis();

        for (int index = 0; index < this.addresses.size(); index++) {
            if (this.isRemaining(index)) {
                this.delivery.resend(index, now);
            }

            if (this.isAwaitingDeparture(index) && this.departure.isDue(index, now, resendMillis)) {
                this.sendDeparture(index, now);
            }
        }

        this.barrier.resend(now);
    }
}
