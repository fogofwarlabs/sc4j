package org.fogofwarlabs.sc4j.engine.lockstep;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

/**
 * Runs the all-turns barrier of one machine of a lockstep session, independent of how the turns travel: it holds every participant's turns
 * ({@link TurnLog}), takes the next turn of every participant once all of them arrived, tracks the participants it awaits
 * ({@link WaitingPeers}), takes departure notices and agrees the drop of a participant with the others. A carrier (a datagram transport, the
 * in-memory network) hands it what arrives ({@link #addTurn}, {@link #takeDepartureNotice}, {@link #takeDropReport}) and carries its drop
 * reports and relays ({@link DropMessenger}); so every transport has the same departures, drops and waiting.
 * <p>
 * The receive ({@link #receive}) takes the participants' turns in their list order (the execution order), the local participant's own turns
 * ({@link #addLocalTurn}) included. Lost, duplicated and reordered messages change only when a turn arrives, never which turns a receive
 * returns.
 * <p>
 * A participant that announced its departure with the number of turns it sent ({@link #takeDepartureNotice}) is no longer awaited after its
 * last turn; its departure is reported at that receive ({@link #takeDepartures()}), on every machine the same receive. A participant the
 * barrier awaits is overdue after the waiting state's overdue time and dropped after its drop time or when a person requests it; the drop is
 * agreed by all remaining participants (the drop agreement: every machine runs the dropped participant's turns up to the same turn and reports
 * its departure at the same receive). The dropped participant learns it from the reports and receives no more turns
 * ({@link #isLocalDropped()}).
 * <p>
 * Determinism contract: the turns of one receive are the same on every machine, in the same order. The clock times passed in only decide
 * when a participant is dropped and when a message goes out again. The barrier is not thread-safe.
 */
public final class TurnBarrier {
    private final @NotNull List<@NotNull LockstepPeer> peers;
    private final @NotNull BarrierPeer @NotNull [] members;
    private final int localIndex;

    private final @NotNull WaitingPeers waiting;
    private final @NotNull DropAgreement agreement;

    private final @NotNull List<@NotNull PeerTurn> turns;
    private final @NotNull List<@NotNull LockstepPeer> awaited;
    private final @NotNull List<@NotNull PeerDeparture> departures;

    private int received;

    private boolean localDropped;
    private @Nullable PeerDeparture localDeparture;

    /**
     * Creates a {@link TurnBarrier} instance before the first turn.
     * <p>
     * The peers must not be empty, must name each participant once (by instance and by peer number) and must include the local participant.
     *
     * @param peers        every participant in execution order, the local one included; copied
     * @param localPeer    the local participant
     * @param waiting      the waiting state of the barrier, with its overdue and drop times
     * @param resendMillis the time after which a drop report or relay goes out again
     * @param messenger    the carrier of the drop reports and relays
     * @throws IllegalArgumentException if the peers break these rules
     */
    public TurnBarrier(@NotNull List<@NotNull LockstepPeer> peers, @NotNull LockstepPeer localPeer,
                       @NotNull WaitingPeers waiting, long resendMillis, @NotNull DropMessenger messenger) {
        BarrierPeer[] created = new BarrierPeer[peers.size()];
        int local = -1;

        for (int index = 0; index < peers.size(); index++) {
            LockstepPeer peer = peers.get(index);

            for (int other = 0; other < index; other++) {
                if (peers.get(other) == peer || peers.get(other).getNumber() == peer.getNumber()) {
                    throw Exceptions.newIllegalArgumentException("{0} takes part twice.", peer);
                }
            }

            created[index] = new BarrierPeer(peer, index);

            if (peer == localPeer) {
                local = index;
            }
        }

        if (local < 0) {
            throw Exceptions.newIllegalArgumentException("{0} does not take part in the lockstep session.", localPeer);
        }

        this.peers      = List.copyOf(peers);
        this.members    = created;
        this.localIndex = local;

        this.waiting   = waiting;
        this.agreement = new DropAgreement(created, local, resendMillis, messenger);

        this.turns      = new ArrayList<>(created.length);
        this.awaited    = new ArrayList<>(created.length);
        this.departures = new ArrayList<>();

        this.received = 0;

        this.localDropped   = false;
        this.localDeparture = null;
    }

    /**
     * @return every participant in execution order, the local one included
     */
    public @NotNull List<@NotNull LockstepPeer> getPeers() {
        return this.peers;
    }

    /**
     * @return the index of the local participant in execution order
     */
    public int getLocalIndex() {
        return this.localIndex;
    }

    /**
     * @return the receives that took every participant's turn so far
     */
    public int getReceived() {
        return this.received;
    }

    /**
     * @return the waiting state of the barrier (the awaited and overdue participants and since when)
     */
    public @NotNull WaitingPeers getWaitingPeers() {
        return this.waiting;
    }

    /**
     * @return {@code true} if the other participants dropped the local one, {@code false} otherwise
     */
    public boolean isLocalDropped() {
        return this.localDropped;
    }

    /**
     * @return the local participant's departure once the session ended for it ({@link DepartureKind#LEFT} after its own leave, {@link DepartureKind#DROPPED} once the others dropped it), or {@code null} while it takes part
     */
    public @Nullable PeerDeparture getLocalDeparture() {
        return this.localDeparture;
    }

    /**
     * Finds a participant's index.
     *
     * @param peer the participant
     * @return the participant's index in execution order, or {@code -1} if it does not take part
     */
    public int indexOf(@NotNull LockstepPeer peer) {
        for (BarrierPeer member : this.members) {
            if (member.peer == peer) {
                return member.index;
            }
        }

        return -1;
    }

    /**
     * Returns how many turns of a participant the barrier holds without gap, past its agreed last turn included.
     *
     * @param index the participant's index
     * @return the count of the participant's turns held without gap
     */
    public int getHeldTurns(int index) {
        return this.members[index].getHeldTurns();
    }

    /**
     * Returns how many turns of a participant the barrier holds without gap, none past the agreed last turn of a departed participant.
     *
     * @param index the participant's index
     * @return the count of the participant's readable turns
     */
    public int getReadableTurns(int index) {
        return this.members[index].getReadableTurns();
    }

    /**
     * Returns a readable turn of a participant without taking it: the receive still takes it at its step.
     *
     * @param index    the participant's index
     * @param sequence the sequence number of the turn
     * @return the turn bytes, without copying, or {@code null} if the barrier does not hold it (not arrived yet, past the agreed last turn, or forgotten after its receive)
     */
    public byte @Nullable [] peekTurn(int index, int sequence) {
        BarrierPeer member = this.members[index];

        return sequence < member.getReadableTurns() ? member.log.getTurn(sequence) : null;
    }

    /**
     * @param index the participant's index
     * @return {@code true} if the participant announced its departure or was dropped at this machine, {@code false} otherwise
     */
    public boolean isDeparting(int index) {
        return this.members[index].isDeparting();
    }

    /**
     * @param index the participant's index
     * @return {@code true} if this machine dropped the participant, {@code false} otherwise
     */
    public boolean isDropped(int index) {
        return this.members[index].dropped;
    }

    /**
     * @param index the participant's index
     * @return {@code true} if a receive reported the participant's departure, {@code false} otherwise
     */
    public boolean isDepartureReported(int index) {
        return this.members[index].departureReported;
    }


    /**
     * Tests whether the barrier takes a turn of an owner from a sender: a participant's own turns until this machine dropped it, and a dropped
     * participant's turns as relays of the remaining participants. The local participant's turns never come from elsewhere.
     *
     * @param sender the index of the sending participant
     * @param owner  the index of the participant whose turn it is
     * @return {@code true} if the turn is taken, {@code false} otherwise
     */
    public boolean acceptsTurn(int sender, int owner) {
        BarrierPeer from = this.members[sender];

        if (sender == this.localIndex || owner == this.localIndex || from.dropped) {
            return false;
        }

        return owner == sender || this.members[owner].dropped && !from.isDeparting();
    }

    /**
     * Tests whether a turn of a participant would be stored: not held yet, not too far ahead and not past the participant's departure.
     *
     * @param owner    the index of the participant
     * @param sequence the sequence number of the turn
     * @return {@code true} if the turn would be stored, {@code false} otherwise
     */
    public boolean isExpected(int owner, int sequence) {
        BarrierPeer member = this.members[owner];

        return member.log.isExpected(sequence) && !member.isGoneAt(sequence);
    }

    /**
     * Returns an array for a turn of a participant, reused from its forgotten turns where possible ({@link TurnLog#obtainArray}).
     *
     * @param owner  the index of the participant
     * @param length the length of the turn
     * @return the array, of exactly that length
     */
    public byte @NotNull [] obtainTurnArray(int owner, int length) {
        return this.members[owner].log.obtainArray(length);
    }

    /**
     * Stores an arrived turn of a participant; a turn that is not expected ({@link #isExpected}) is ignored.
     *
     * @param owner    the index of the participant
     * @param sequence the sequence number of the turn
     * @param turn     the turn bytes, which the barrier owns from now on
     */
    public void addTurn(int owner, int sequence, byte @NotNull [] turn) {
        BarrierPeer member = this.members[owner];

        if (member.isGoneAt(sequence)) {
            member.log.discard(turn);
        } else {
            member.log.add(sequence, turn);
        }
    }

    /**
     * Stores the local participant's next turn as it is sent: a copy of the bytes.
     *
     * @param turn   the bytes holding the turn
     * @param length the length of the turn
     */
    public void addLocalTurn(byte @NotNull [] turn, int length) {
        TurnLog log = this.members[this.localIndex].log;
        byte[] copy = log.obtainArray(length);

        System.arraycopy(turn, 0, copy, 0, length);
        log.add(log.getHeldTurns(), copy);
    }

    /**
     * Takes a participant's departure notice: it sent the given number of turns before it left. A notice of a participant that departed already,
     * or one whose last turn this machine received past, is ignored.
     *
     * @param sender         the index of the leaving participant
     * @param reason         the departure reason, the session's own code
     * @param departureTurns the number of turns the participant sent
     * @param now            the time of the carrier's clock
     */
    public void takeDepartureNotice(int sender, int reason, int departureTurns, long now) {
        BarrierPeer member = this.members[sender];

        if (sender != this.localIndex && !member.isDeparting() && departureTurns >= this.received) {
            member.depart(new PeerDeparture(member.peer, DepartureKind.LEFT, reason), departureTurns);
            this.agreement.resendReports(now);
        }
    }

    /**
     * Takes another participant's drop report: a report of the local participant tells this machine it was dropped; a report of another
     * participant drops it here too and joins the agreement. A report of a sender this machine dropped, or with invalid counts, is ignored.
     *
     * @param sender  the index of the reporting participant
     * @param dropped the index of the dropped participant
     * @param report  the report, read during the call
     * @param now     the time of the carrier's clock
     */
    public void takeDropReport(int sender, int dropped, @NotNull DropReport report, long now) {
        BarrierPeer from = this.members[sender];
        BarrierPeer target = this.members[dropped];

        if (sender == this.localIndex || target == from || from.dropped ||
            report.getHeldTurns() < 0 || report.getDropCount() < 0 || report.getLastTurns() < DropReport.NOT_AGREED) {
            return;
        }

        if (dropped == this.localIndex) {
            this.localDropped = true;

            if (this.localDeparture == null) {
                this.localDeparture = new PeerDeparture(target.peer, DepartureKind.DROPPED, PeerDeparture.NO_REASON);
            }

            return;
        }

        this.agreement.drop(target, now);

        PeerDeparture departure = target.departure;

        // A departure notice that reached any remaining participant wins over a drop.
        if (report.getKind() == DepartureKind.LEFT &&
            departure != null && departure.getKind() == DepartureKind.DROPPED && !target.departureReported) {
            target.departure = new PeerDeparture(target.peer, DepartureKind.LEFT, report.getReason());
        }

        this.agreement.takeReport(from, target, report);
    }

    /**
     * Notes the local participant's own leave as its local departure.
     *
     * @param reason the departure reason, the session's own code
     */
    public void leave(int reason) {
        if (this.localDeparture == null) {
            this.localDeparture = new PeerDeparture(this.members[this.localIndex].peer, DepartureKind.LEFT, reason);
        }
    }

    /**
     * Sends the due drop reports and the relays of the dropped participants' turns again.
     *
     * @param now the time of the carrier's clock
     */
    public void resend(long now) {
        this.agreement.resend(now);
    }

    /**
     * Takes the next turn of every participant once all of them arrived. A receive that misses a turn updates the waiting state with the
     * awaited participants and drops the ones that are due; once the local participant was dropped, every receive misses.
     *
     * @param now the time of the carrier's clock
     * @return the participants' turns in execution order, a list and turns the barrier reuses at its next receive, or {@code null} while a participant's turn is missing
     */
    public @Nullable List<@NotNull PeerTurn> receive(long now) {
        if (this.localDropped) {
            BarrierPeer local = this.members[this.localIndex];

            if (!local.departureReported) {
                local.departureReported = true;
                this.departures.add(new PeerDeparture(local.peer, DepartureKind.DROPPED, PeerDeparture.NO_REASON));
            }

            return null;
        }

        this.agreement.settle(now);
        this.agreement.lower(now);

        int step = this.received;
        BitSet departedSet = this.agreement.computeDepartedSet();
        boolean complete = true;

        this.awaited.clear();

        for (BarrierPeer member : this.members) {
            // A dropped participant's turns past its drop count wait for the agreed last turn, which may end before them.
            boolean agreementPending = member.dropped && member.departureTurns == BarrierPeer.UNSETTLED && step >= member.dropCount;

            if (member.isGoneAt(step) || member.getHeldTurns() > step && !agreementPending) {
                continue;
            }

            complete = false;

            if (member.dropped) {
                this.agreement.addWitnesses(member, departedSet, this.awaited);
            } else if (member.index != this.localIndex && !this.awaited.contains(member.peer)) {
                this.awaited.add(member.peer);
            }
        }

        if (!complete) {
            this.waitFor(now);

            return null;
        }

        this.waiting.clear();
        this.turns.clear();

        for (BarrierPeer member : this.members) {
            PeerDeparture departure = member.departure;

            if (departure != null && member.isGoneAt(step)) {
                if (!member.departureReported) {
                    member.departureReported = true;
                    this.departures.add(departure);
                }

                continue;
            }

            member.turn.setTurn(member.log.getTurn(step));
            this.turns.add(member.turn);
        }

        this.received++;

        for (BarrierPeer member : this.members) {
            member.log.forget(this.received);
        }

        return this.turns;
    }

    /**
     * Takes the departures of the participants that the receives since the previous call no longer waited for: a departure is reported at
     * the first receive without a turn of the participant, on every machine the same receive. The local participant's own departure is
     * reported once the others dropped it.
     *
     * @return the departures in the order of the receives, the participants' execution order within one receive; empty if there is none
     */
    public @NotNull List<@NotNull PeerDeparture> takeDepartures() {
        if (this.departures.isEmpty()) {
            return List.of();
        }

        List<PeerDeparture> taken = List.copyOf(this.departures);

        this.departures.clear();

        return taken;
    }

    /**
     * Updates the waiting state with the participants a missed receive awaits and drops the ones that are due.
     */
    private void waitFor(long now) {
        this.waiting.update(this.awaited, now);

        for (LockstepPeer peer : this.waiting.takeDueDrops()) {
            this.agreement.drop(this.members[this.indexOf(peer)], now);
        }
    }
}
