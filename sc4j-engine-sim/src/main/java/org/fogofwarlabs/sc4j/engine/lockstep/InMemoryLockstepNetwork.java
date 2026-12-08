package org.fogofwarlabs.sc4j.engine.lockstep;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.session.PeerTiming;
import org.fogofwarlabs.sc4j.engine.session.TickInputTransport;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.function.LongSupplier;

/**
 * Connects the participants of a lockstep session inside one process: the engine's in-memory {@link LockstepTransport} and
 * {@link TickInputTransport}, for tests, local multi-machine simulations and a single-machine session (one participant, its turns come back
 * to it). Every participant's transport runs a {@link TurnBarrier}, so departures, waiting and the agreed drop of a participant behave as on a
 * datagram network: a sent turn and a departure notice reach every other participant at once, a drop report at the receiver's next receive.
 * Its {@link PeerTiming} reports the tick a participant set last, at once, and a round trip time of {@code 0}.
 * <p>
 * A participant that left ({@link LockstepTransport#leave}) is no longer waited for once its turns sent before were received, and each other
 * participant's transport reports its departure ({@link LockstepTransport#takeDepartures()}) at that receive; its own transport accepts no
 * further turn. A network with a clock ({@link #InMemoryLockstepNetwork(List, LongSupplier, long, long)}) drops a participant the barriers
 * await for the drop time, for example one that was disconnected ({@link #disconnect}), by the agreement of the others; without a clock
 * nobody is ever overdue. The network is not thread-safe: the participants run on one thread, or the caller synchronizes them.
 */
public final class InMemoryLockstepNetwork {
    /**
     * The overdue and drop time of a network without a clock: never.
     */
    private static final long NEVER_DUE = Long.MAX_VALUE;

    /**
     * Holds one drop report queued at its receiver.
     */
    private static final class QueuedReport {
        private final int sender;
        private final int dropped;
        private final @NotNull DropReport report;

        private QueuedReport(int sender, int dropped, @NotNull DropReport report) {
            this.sender  = sender;
            this.dropped = dropped;
            this.report  = report;
        }
    }

    /**
     * The transport of one participant.
     */
    private final class Transport implements TickInputTransport, PeerTiming, DropMessenger {
        private final int index;

        private final @NotNull TurnBarrier barrier;
        private final @NotNull ArrayDeque<@NotNull QueuedReport> reports;

        private int sent;
        private int localTick;

        private boolean left;
        private boolean connected;

        private Transport(int index, @NotNull LockstepPeer peer) {
            InMemoryLockstepNetwork network = InMemoryLockstepNetwork.this;

            this.index = index;

            this.barrier = new TurnBarrier(network.peers, peer, new WaitingPeers(new WaitingTimes(network.overdueMillis, 0L, network.dropMillis)),
                                           network.dropMillis, this);
            this.reports = new ArrayDeque<>();

            this.sent      = 0;
            this.localTick = 0;

            this.left      = false;
            this.connected = true;
        }

        /**
         * @return every participant's peer in execution order, the local one included
         */
        @Override
        public @NotNull List<@NotNull LockstepPeer> getPeers() {
            return InMemoryLockstepNetwork.this.peers;
        }

        /**
         * @return the local turns sent and not yet received back
         */
        @Override
        public int getTurnsInTransit() {
            return this.sent - this.barrier.getReceived();
        }

        /**
         * Returns how many inputs of a participant the transport holds without gap from its first one: the participant's inputs of the
         * ticks below the returned count arrived. A participant that departed holds no input past its last one.
         *
         * @param peer the participant
         * @return the count of the participant's inputs held without gap, the local participant's sent inputs for itself
         * @throws IllegalArgumentException if the peer does not take part
         */
        @Override
        public int getHeldTurns(@NotNull LockstepPeer peer) {
            return this.barrier.getReadableTurns(InMemoryLockstepNetwork.this.requireIndex(peer));
        }

        /**
         * Returns a held input of a participant without taking it: the receive still takes it at its tick.
         *
         * @param peer the participant
         * @param tick the tick of the input
         * @return the input bytes, without copying, or {@code null} if the transport does not hold it (not arrived yet, or forgotten after its tick was confirmed)
         * @throws IllegalArgumentException if the peer does not take part
         */
        @Override
        public byte @Nullable [] peekTurn(@NotNull LockstepPeer peer, int tick) {
            return this.barrier.peekTurn(InMemoryLockstepNetwork.this.requireIndex(peer), tick);
        }

        /**
         * @return the transport itself: the participants' ticks as they set them, without delay
         */
        @Override
        public @NotNull PeerTiming getPeerTiming() {
            return this;
        }

        /**
         * Sets the local tick, which the other participants see at once.
         *
         * @param tick the next tick the local participant runs
         */
        @Override
        public void setLocalTick(int tick) {
            this.localTick = tick;
        }

        /**
         * Returns the tick a participant set last.
         *
         * @param peer the participant
         * @return the participant's latest tick
         * @throws IllegalArgumentException if the peer does not take part
         */
        @Override
        public int getRemoteTick(@NotNull LockstepPeer peer) {
            return InMemoryLockstepNetwork.this.transports.get(InMemoryLockstepNetwork.this.requireIndex(peer)).localTick;
        }

        /**
         * Returns how many ticks a participant runs ahead of the local participant.
         *
         * @param peer the participant
         * @return the participant's tick less the local one, negative if it runs behind
         * @throws IllegalArgumentException if the peer does not take part
         */
        @Override
        public int getRemoteAdvantage(@NotNull LockstepPeer peer) {
            return this.getRemoteTick(peer) - this.localTick;
        }

        /**
         * Returns the round trip time to a participant: none in memory.
         *
         * @param peer the participant
         * @return {@code 0}
         */
        @Override
        public long getRoundTripMillis(@NotNull LockstepPeer peer) {
            return 0L;
        }

        /**
         * @return the waiting state of the all-turns barrier (the awaited and overdue participants, their connection states and the countdown)
         */
        @Override
        public @NotNull WaitingPeers getWaitingState() {
            return this.barrier.getWaitingState();
        }

        /**
         * @return the local participant's departure once the session ended for it ({@link DepartureKind#LEFT} after its own leave, {@link DepartureKind#DROPPED} once the others dropped it), or {@code null} while it takes part
         */
        @Override
        public @Nullable PeerDeparture getLocalDeparture() {
            return this.barrier.getLocalDeparture();
        }


        /**
         * Sends the local participant's next turn: every other participant holds a copy at once.
         *
         * @param turn the turn bytes, copied
         * @throws IllegalStateException if the participant left
         */
        @Override
        public void sendTurn(byte @NotNull [] turn) {
            this.requireJoined();
            this.barrier.addLocalTurn(turn, turn.length);

            for (Transport receiver : InMemoryLockstepNetwork.this.transports) {
                if (receiver != this && this.reaches(receiver)) {
                    receiver.takeTurn(this.index, this.index, this.sent, turn);
                }
            }

            this.sent++;
        }

        /**
         * Takes the next turn of every participant once all of them arrived: first takes the queued drop reports and sends the due ones.
         *
         * @return the participants' turns in execution order, valid until the next receive, or {@code null} while a participant's turn is missing
         * @throws IllegalStateException if the participant left
         */
        @Override
        public @Nullable List<@NotNull PeerTurn> receiveTurns() {
            this.requireJoined();

            long now = InMemoryLockstepNetwork.this.clock.getAsLong();
            QueuedReport queued = this.reports.pollFirst();

            while (queued != null) {
                this.barrier.takeDropReport(queued.sender, queued.dropped, queued.report, now);
                queued = this.reports.pollFirst();
            }

            this.barrier.resend(now);

            return this.barrier.receive(now);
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
         * Leaves the session: the other participants take the local participant's departure ({@link #takeDepartures()}) once they received
         * every turn sent before it.
         *
         * @param reason the departure reason
         */
        @Override
        public void leave(@NotNull DepartureReason reason) {
            if (this.left) {
                return;
            }

            long now = InMemoryLockstepNetwork.this.clock.getAsLong();

            this.left = true;
            this.barrier.leave(reason);

            for (Transport receiver : InMemoryLockstepNetwork.this.transports) {
                if (receiver != this && this.reaches(receiver)) {
                    receiver.barrier.takeDepartureNotice(this.index, reason, this.sent, now);
                }
            }
        }

        /**
         * Queues a drop report at its receiver, which takes it at its next receive.
         *
         * @param receiver the index of the receiving participant
         * @param dropped  the index of the dropped participant
         * @param report   the report, valid only during the call
         */
        @Override
        public void sendDropReport(int receiver, int dropped, @NotNull DropReport report) {
            Transport target = InMemoryLockstepNetwork.this.transports.get(receiver);
            DropReport copy = new DropReport();

            if (!this.reaches(target)) {
                return;
            }

            copy.set(report.getHeldTurns(), report.getDropCount(), report.getLastTurns(), report.getKind(), report.getReason());
            copy.getDepartedSet().or(report.getDepartedSet());
            target.reports.addLast(new QueuedReport(this.index, dropped, copy));
        }

        /**
         * Hands a relayed turn of a dropped participant to its receiver at once.
         *
         * @param receiver the index of the receiving participant
         * @param owner    the index of the dropped participant
         * @param sequence the sequence number of the turn
         * @param turn     the turn bytes, valid only during the call
         */
        @Override
        public void relayTurn(int receiver, int owner, int sequence, byte @NotNull [] turn) {
            Transport target = InMemoryLockstepNetwork.this.transports.get(receiver);

            if (this.reaches(target)) {
                target.takeTurn(this.index, owner, sequence, turn);
            }
        }

        private boolean reaches(@NotNull Transport receiver) {
            return this.connected && receiver.connected;
        }

        /**
         * Stores a copy of a turn another participant sent, if the barrier takes it.
         */
        private void takeTurn(int sender, int owner, int sequence, byte @NotNull [] turn) {
            if (!this.barrier.acceptsTurn(sender, owner) || !this.barrier.isExpected(owner, sequence)) {
                return;
            }

            byte[] copy = this.barrier.obtainTurnArray(owner, turn.length);

            System.arraycopy(turn, 0, copy, 0, turn.length);
            this.barrier.addTurn(owner, sequence, copy);
        }

        private void requireJoined() {
            if (this.left) {
                throw Exceptions.newIllegalStateException("{0} left the in-memory session.", InMemoryLockstepNetwork.this.peers.get(this.index));
            }
        }
    }

    private final @NotNull List<@NotNull LockstepPeer> peers;

    private final @NotNull LongSupplier clock;
    private final long overdueMillis;
    private final long dropMillis;

    private final @NotNull List<@NotNull Transport> transports;

    /**
     * Creates an {@link InMemoryLockstepNetwork} instance with one transport per participant and without a clock: nobody is ever overdue or
     * dropped.
     *
     * @param peers the participants in execution order, copied
     * @throws IllegalArgumentException if the list is empty or names a participant twice
     */
    public InMemoryLockstepNetwork(@NotNull List<@NotNull LockstepPeer> peers) {
        this(peers, () -> 0L, NEVER_DUE, NEVER_DUE);
    }

    /**
     * Creates an {@link InMemoryLockstepNetwork} instance with one transport per participant whose barriers wait by a clock: a participant
     * awaited for the overdue time is overdue, and one awaited for the drop time is dropped by the agreement of the others. A drop report goes
     * out again after the drop time.
     *
     * @param peers         the participants in execution order, copied
     * @param clock         the clock of the waiting in milliseconds, which only moves forward
     * @param overdueMillis the time after which an awaited participant is overdue, {@code 0} or more
     * @param dropMillis    the time after which an awaited participant is dropped, at least the overdue time
     * @throws IllegalArgumentException if the list is empty or names a participant twice, or the times break these rules
     */
    public InMemoryLockstepNetwork(@NotNull List<@NotNull LockstepPeer> peers, @NotNull LongSupplier clock, long overdueMillis, long dropMillis) {
        if (peers.isEmpty()) {
            throw Exceptions.newIllegalArgumentException("An in-memory lockstep session needs a participant.");
        }

        this.peers = List.copyOf(peers);

        this.clock         = clock;
        this.overdueMillis = overdueMillis;
        this.dropMillis    = dropMillis;

        this.transports = new ArrayList<>(peers.size());

        for (int index = 0; index < peers.size(); index++) {
            this.transports.add(new Transport(index, this.peers.get(index)));
        }
    }

    /**
     * @return the participants in execution order
     */
    public @NotNull List<@NotNull LockstepPeer> getPeers() {
        return this.peers;
    }

    /**
     * Returns the transport of one participant.
     *
     * @param peer the participant
     * @return the participant's transport
     * @throws IllegalArgumentException if the peer does not take part
     */
    public @NotNull TickInputTransport getTransport(@NotNull LockstepPeer peer) {
        return this.transports.get(this.requireIndex(peer));
    }


    /**
     * Disconnects a participant, as if its machine vanished: nothing it sends from now on reaches the others, and nothing reaches it.
     *
     * @param peer the participant
     * @throws IllegalArgumentException if the peer does not take part
     */
    public void disconnect(@NotNull LockstepPeer peer) {
        Transport transport = this.transports.get(this.requireIndex(peer));

        transport.connected = false;
        transport.reports.clear();
    }

    private int requireIndex(@NotNull LockstepPeer peer) {
        int index = this.peers.indexOf(peer);

        if (index < 0) {
            throw Exceptions.newIllegalArgumentException("{0} does not take part in the in-memory session.", peer);
        }

        return index;
    }
}
