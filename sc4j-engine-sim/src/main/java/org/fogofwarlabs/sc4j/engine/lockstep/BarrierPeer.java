package org.fogofwarlabs.sc4j.engine.lockstep;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.BitSet;

/**
 * Holds the state of one participant at the {@link TurnBarrier} of one machine: its turns, its departure with the agreed last turn and, once
 * it is dropped, the drop reports of the others.
 */
final class BarrierPeer {
    /**
     * The turn count of a dropped participant whose last turn is not agreed yet.
     */
    static final int UNSETTLED = Integer.MAX_VALUE;
    /**
     * A drop report not received yet.
     */
    static final int NO_REPORT = DropReport.NOT_AGREED;
    /**
     * The send time of a message never sent.
     */
    static final long NEVER = Long.MIN_VALUE;

    final @NotNull LockstepPeer peer;
    final int index;
    final @NotNull TurnLog log;
    final @NotNull PeerTurn turn;

    @Nullable PeerDeparture departure;
    int departureTurns;
    boolean departureReported;

    boolean dropped;
    int dropCount;
    int @Nullable [] dropReports;
    int @Nullable [] reportedDropCounts;
    int @Nullable [] reportedLastTurns;
    @Nullable BitSet @Nullable [] reportedDepartedSets;
    long @Nullable [] dropReportSentTimes;
    long @Nullable [] relaySentTimes;

    BarrierPeer(@NotNull LockstepPeer peer, int index) {
        this.peer  = peer;
        this.index = index;
        this.log   = new TurnLog();
        this.turn  = new PeerTurn(peer, new byte[0]);

        this.departure         = null;
        this.departureTurns    = -1;
        this.departureReported = false;

        this.dropped              = false;
        this.dropCount            = 0;
        this.dropReports          = null;
        this.reportedDropCounts   = null;
        this.reportedLastTurns    = null;
        this.reportedDepartedSets = null;
        this.dropReportSentTimes  = null;
        this.relaySentTimes       = null;
    }

    /**
     * @return the participant's turns held without gap, from its first one
     */
    int getHeldTurns() {
        return this.log.getHeldTurns();
    }

    /**
     * @return the participant's turns held without gap, none past its agreed last turn
     */
    int getReadableTurns() {
        return this.departure != null ? Math.min(this.getHeldTurns(), this.departureTurns) : this.getHeldTurns();
    }

    /**
     * @return {@code true} if the participant announced its departure or was dropped, {@code false} otherwise
     */
    boolean isDeparting() {
        return this.departure != null;
    }

    /**
     * Tests whether the participant has no turn at a receive any more.
     *
     * @param step the receive, {@code 0} for the first
     * @return {@code true} if the participant departed before the receive, {@code false} otherwise
     */
    boolean isGoneAt(int step) {
        return this.departure != null && step >= this.departureTurns;
    }

    /**
     * @return the agreed number of the participant's turns every machine runs, or {@link #NO_REPORT} while it is not agreed
     */
    int getReportedLastTurns() {
        return this.departureTurns == UNSETTLED ? NO_REPORT : this.departureTurns;
    }


    void depart(@NotNull PeerDeparture departure, int departureTurns) {
        this.departure      = departure;
        this.departureTurns = departureTurns;

        this.log.discardFrom(departureTurns);
    }

    /**
     * Drops the participant: its last turn is agreed from the drop reports, unless it announced its departure and every turn before it
     * arrived. The turns held at the drop are this machine's drop count.
     */
    void drop(int participantCount) {
        PeerDeparture known = this.departure;

        this.dropped              = true;
        this.dropCount            = this.getHeldTurns();
        this.dropReports          = new int[participantCount];
        this.reportedDropCounts   = new int[participantCount];
        this.reportedLastTurns    = new int[participantCount];
        this.reportedDepartedSets = new BitSet[participantCount];
        this.dropReportSentTimes  = new long[participantCount];
        this.relaySentTimes       = new long[participantCount];

        Arrays.fill(this.dropReports, NO_REPORT);
        Arrays.fill(this.reportedDropCounts, NO_REPORT);
        Arrays.fill(this.reportedLastTurns, NO_REPORT);
        Arrays.fill(this.dropReportSentTimes, NEVER);
        Arrays.fill(this.relaySentTimes, NEVER);

        if (known == null) {
            this.departure      = new PeerDeparture(this.peer, DepartureKind.DROPPED, DepartureReason.NONE);
            this.departureTurns = UNSETTLED;
        } else if (this.getHeldTurns() < this.departureTurns) {
            this.departureTurns = UNSETTLED;
        }
    }
}
