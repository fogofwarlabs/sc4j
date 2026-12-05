package org.fogofwarlabs.sc4j.engine.lockstep;

import org.jetbrains.annotations.NotNull;

import java.util.Arrays;
import java.util.BitSet;
import java.util.List;

/**
 * Agrees the last turn of every dropped participant among the remaining participants of a {@link TurnBarrier}, the same on every machine.
 * <p>
 * Each machine that drops a participant (by its own timeout or on another's drop report) stops taking turns from it and reports, again every
 * resend interval, its drop count (how many of the participant's turns it held without gap when it dropped it, fixed from then on), how many it
 * holds now, its departed set (every participant it knows to have left or been dropped) and, once known, the agreed last turn. A machine
 * agrees the last turn once every participant it counts as remaining reported with the same departed set as its own: the highest drop count
 * among them and its own. It takes an agreed last turn that a remaining participant reports instead, so a machine whose departed set changed
 * later (a second drop or a departure during the agreement) follows the first agreement and the session cannot split. A departed set that
 * changes sends the reports again at once. A participant that holds more of the dropped participant's turns than another reported relays them,
 * so every machine runs the dropped participant's turns up to the same turn; until the last turn is agreed, a machine runs none of them past
 * its own drop count. Relays come only from remaining participants.
 * <p>
 * The reports also carry the departure the sender knows: a participant whose departure notice reached a machine before that machine dropped
 * it left with the notice's reason, and that departure wins over a drop on every machine.
 * <p>
 * When the participants that held the dropped participant's turns up to the agreed last turn depart before they relayed them, a machine that
 * misses such turns lowers the last turn, once every participant it counts as remaining reported with the same departed set as its own, to the
 * most turns any of them holds; every machine lowers it to the same turn by the same rule.
 */
final class DropAgreement {
    private final @NotNull BarrierPeer @NotNull [] members;
    private final int localIndex;

    private final long resendMillis;
    private final @NotNull DropMessenger messenger;

    private final @NotNull DropReport outgoing;
    private final @NotNull BitSet departedSet;

    DropAgreement(@NotNull BarrierPeer @NotNull [] members, int localIndex, long resendMillis, @NotNull DropMessenger messenger) {
        this.members    = members;
        this.localIndex = localIndex;

        this.resendMillis = resendMillis;
        this.messenger    = messenger;

        this.outgoing    = new DropReport();
        this.departedSet = new BitSet(members.length);
    }

    /**
     * Computes the indexes of the participants this machine knows to have left or been dropped into the agreement's reused set.
     *
     * @return the departed set, valid until the next call
     */
    @NotNull BitSet computeDepartedSet() {
        BitSet departed = this.departedSet;

        departed.clear();

        for (BarrierPeer member : this.members) {
            if (member.isDeparting()) {
                departed.set(member.index);
            }
        }

        return departed;
    }

    /**
     * Drops a participant at this machine: it takes no more turns from it, fixes its drop count and waits for the reports of every remaining
     * participant. The departed set changed, so every drop report goes out again at once.
     */
    void drop(@NotNull BarrierPeer member, long now) {
        if (member.dropped || member.index == this.localIndex) {
            return;
        }

        member.drop(this.members.length);
        this.resendReports(now);
    }

    /**
     * Takes another participant's report of a dropped participant.
     */
    void takeReport(@NotNull BarrierPeer sender, @NotNull BarrierPeer dropped, @NotNull DropReport report) {
        int[] reports = dropped.dropReports;
        int[] dropCounts = dropped.reportedDropCounts;
        int[] lastTurns = dropped.reportedLastTurns;
        BitSet[] departedSets = dropped.reportedDepartedSets;

        if (reports == null || dropCounts == null || lastTurns == null || departedSets == null) {
            return;
        }

        BitSet departed = departedSets[sender.index];

        if (departed == null) {
            departed = new BitSet(this.members.length);

            departedSets[sender.index] = departed;
        }

        reports[sender.index]    = Math.max(reports[sender.index], report.getHeldTurns());
        dropCounts[sender.index] = report.getDropCount();
        lastTurns[sender.index]  = Math.max(lastTurns[sender.index], report.getLastTurns());

        departed.clear();
        departed.or(report.getDepartedSet());
    }

    /**
     * Sends every drop report again at once, after the departed set or an agreed last turn changed.
     */
    void resendReports(long now) {
        for (BarrierPeer dropped : this.members) {
            long[] sentTimes = dropped.dropReportSentTimes;

            if (sentTimes != null) {
                Arrays.fill(sentTimes, BarrierPeer.NEVER);
                this.sendReports(dropped, now);
            }
        }
    }

    /**
     * Sends the due drop reports and relays of every dropped participant.
     */
    void resend(long now) {
        for (BarrierPeer dropped : this.members) {
            if (dropped.dropped) {
                this.sendReports(dropped, now);
                this.relayTurns(dropped, now);
            }
        }
    }

    /**
     * Agrees the last turn of every dropped participant whose drop is not agreed yet: a remaining participant's agreed last turn if one
     * reports it, otherwise, once every remaining participant reported with this machine's departed set, the highest drop count of them and
     * of this machine.
     */
    void settle(long now) {
        BitSet departed = this.computeDepartedSet();
        boolean agreed = false;

        for (BarrierPeer dropped : this.members) {
            int[] dropCounts = dropped.reportedDropCounts;
            int[] reportedLastTurns = dropped.reportedLastTurns;
            BitSet[] departedSets = dropped.reportedDepartedSets;
            PeerDeparture departure = dropped.departure;

            if (dropCounts == null || reportedLastTurns == null || departedSets == null || departure == null ||
                dropped.departureTurns != BarrierPeer.UNSETTLED) {
                continue;
            }

            int lastTurns = dropped.dropCount;
            int adopted = BarrierPeer.NO_REPORT;
            boolean complete = true;

            for (BarrierPeer member : this.members) {
                int index = member.index;

                if (index == this.localIndex || member.isDeparting()) {
                    continue;
                }

                if (reportedLastTurns[index] != BarrierPeer.NO_REPORT) {
                    adopted = Math.max(adopted, reportedLastTurns[index]);
                } else if (departed.equals(departedSets[index])) {
                    lastTurns = Math.max(lastTurns, dropCounts[index]);
                } else {
                    complete = false;
                }
            }

            if (adopted != BarrierPeer.NO_REPORT || complete) {
                dropped.depart(departure, adopted != BarrierPeer.NO_REPORT ? adopted : lastTurns);
                agreed = true;
            }
        }

        if (agreed) {
            this.resendReports(now);
        }
    }

    /**
     * Lowers the agreed last turn of every dropped participant whose turns before it this machine misses and no remaining participant holds:
     * once every remaining participant reported with this machine's departed set, to the most turns of the participant any of them and this
     * machine hold.
     */
    void lower(long now) {
        BitSet departed = this.computeDepartedSet();
        boolean lowered = false;

        for (BarrierPeer dropped : this.members) {
            int[] reports = dropped.dropReports;
            BitSet[] departedSets = dropped.reportedDepartedSets;
            PeerDeparture departure = dropped.departure;

            if (reports == null || departedSets == null || departure == null ||
                dropped.departureTurns == BarrierPeer.UNSETTLED || dropped.getHeldTurns() >= dropped.departureTurns) {
                continue;
            }

            int highest = dropped.getHeldTurns();
            boolean complete = true;

            for (BarrierPeer member : this.members) {
                if (member.index == this.localIndex || member.isDeparting()) {
                    continue;
                }

                if (departed.equals(departedSets[member.index])) {
                    highest = Math.max(highest, reports[member.index]);
                } else {
                    complete = false;
                }
            }

            if (complete && highest < dropped.departureTurns) {
                dropped.depart(departure, highest);
                lowered = true;
            }
        }

        if (lowered) {
            this.resendReports(now);
        }
    }

    /**
     * Adds the remaining participants a drop awaits: while the drop's last turn is not agreed, those without a report of this machine's
     * departed set and without an agreed last turn; while this machine misses turns before the agreed last turn, those without a report of
     * this machine's departed set (the lowering needs them); and those that hold more of the dropped participant's turns than this machine.
     */
    void addWitnesses(@NotNull BarrierPeer dropped, @NotNull BitSet departed, @NotNull List<@NotNull LockstepPeer> awaited) {
        int[] reports = dropped.dropReports;
        int[] lastTurns = dropped.reportedLastTurns;
        BitSet[] departedSets = dropped.reportedDepartedSets;

        if (reports == null || lastTurns == null || departedSets == null) {
            return;
        }

        for (BarrierPeer member : this.members) {
            int index = member.index;

            if (index == this.localIndex || member.isDeparting() || awaited.contains(member.peer)) {
                continue;
            }

            boolean reportPending = dropped.departureTurns == BarrierPeer.UNSETTLED ? lastTurns[index] == BarrierPeer.NO_REPORT
                                                                                    : dropped.getHeldTurns() < dropped.departureTurns;
            boolean agreementPending = reportPending && !departed.equals(departedSets[index]);

            if (agreementPending || reports[index] > dropped.getHeldTurns()) {
                awaited.add(member.peer);
            }
        }
    }

    private boolean isResendDue(long sentTime, long now) {
        return sentTime == BarrierPeer.NEVER || now - sentTime >= this.resendMillis;
    }

    /**
     * Sends the report of a dropped participant (the held turns, the drop count, the agreed last turn, the departure this machine knows and its
     * departed set) to every remaining participant and to the dropped one itself, which so learns it was dropped, once their resend interval
     * passed.
     */
    private void sendReports(@NotNull BarrierPeer dropped, long now) {
        long[] sentTimes = dropped.dropReportSentTimes;

        if (sentTimes == null) {
            return;
        }

        PeerDeparture departure = dropped.departure;
        boolean left = departure != null && departure.getKind() == DepartureKind.LEFT;
        boolean prepared = false;

        for (BarrierPeer receiver : this.members) {
            boolean remaining = receiver.index != this.localIndex && !receiver.isDeparting();

            if ((receiver == dropped || remaining) && this.isResendDue(sentTimes[receiver.index], now)) {
                if (!prepared) {
                    this.outgoing.set(dropped.getHeldTurns(), dropped.dropCount, dropped.getReportedLastTurns(),
                                      left ? DepartureKind.LEFT : DepartureKind.DROPPED, left ? departure.getReason() : PeerDeparture.NO_REASON);
                    this.outgoing.getDepartedSet().or(this.computeDepartedSet());
                    prepared = true;
                }

                this.messenger.sendDropReport(receiver.index, dropped.index, this.outgoing);
                sentTimes[receiver.index] = now;
            }
        }
    }

    /**
     * Relays the dropped participant's turns this machine holds to every remaining participant that reported fewer.
     */
    private void relayTurns(@NotNull BarrierPeer dropped, long now) {
        int[] reports = dropped.dropReports;
        long[] sentTimes = dropped.relaySentTimes;

        if (reports == null || sentTimes == null) {
            return;
        }

        int held = dropped.getHeldTurns();

        for (BarrierPeer receiver : this.members) {
            int report = reports[receiver.index];

            if (receiver.index == this.localIndex || receiver.isDeparting() ||
                report == BarrierPeer.NO_REPORT || report >= held || report < dropped.log.getFirstKeptTurn() ||
                !this.isResendDue(sentTimes[receiver.index], now)) {
                continue;
            }

            for (int sequence = report; sequence < held; sequence++) {
                byte[] turn = dropped.log.getTurn(sequence);

                if (turn != null) {
                    this.messenger.relayTurn(receiver.index, dropped.index, sequence, turn);
                }
            }

            sentTimes[receiver.index] = now;
        }
    }
}
