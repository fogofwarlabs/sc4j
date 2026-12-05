package org.fogofwarlabs.sc4j.engine.rollback;

import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.engine.session.DepartureLog;
import org.fogofwarlabs.sc4j.engine.session.PeerTiming;
import org.fogofwarlabs.sc4j.engine.session.SessionRoster;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Balances the speed of a tick-stamped session against the other participants from their reported timing ({@link PeerTiming}): a machine that
 * runs ahead of the slowest other participant by {@value #THRESHOLD} tick or more holds a tick, at most every {@value #SPACING} ticks, so the
 * others' inputs do not arrive late all the time. The advantage is the balanced estimate of both sides' reports. Without timing the session
 * never holds and knows no round trip time.
 */
final class TimeSync {
    /**
     * The tick advantage from which the session holds a tick.
     */
    static final int THRESHOLD = 1;
    /**
     * The ticks between two held ticks.
     */
    static final int SPACING = 4;

    private final @NotNull SessionRoster roster;
    private final @NotNull DepartureLog departures;
    private final @Nullable PeerTiming timing;

    private int tickAdvantage;
    private int lastHeldTick;

    private int holdCount;

    /**
     * Creates a {@link TimeSync} instance that held no tick.
     *
     * @param roster     the participants of the session
     * @param departures the departures of the session, whose participants no longer count
     * @param timing     the transport's timing of the other participants, or {@code null} for none
     */
    TimeSync(@NotNull SessionRoster roster, @NotNull DepartureLog departures, @Nullable PeerTiming timing) {
        this.roster     = roster;
        this.departures = departures;
        this.timing     = timing;

        this.tickAdvantage = 0;
        this.lastHeldTick  = -SPACING;

        this.holdCount = 0;
    }

    /**
     * @return the ticks this machine ran ahead of the slowest other participant at the latest test, {@code 0} or less when it does not run ahead
     */
    int getTickAdvantage() {
        return this.tickAdvantage;
    }

    /**
     * @return the ticks held so far
     */
    int getHoldCount() {
        return this.holdCount;
    }

    /**
     * @return the worst round trip time to the other participants that did not depart, in milliseconds, or {@link PeerTiming#UNKNOWN_ROUND_TRIP}
     */
    long getWorstRoundTripMillis() {
        PeerTiming peerTiming = this.timing;
        long worst = PeerTiming.UNKNOWN_ROUND_TRIP;

        if (peerTiming == null) {
            return worst;
        }

        for (int index = 0; index < this.roster.getCount(); index++) {
            if (index != this.roster.getLocalIndex() && !this.departures.hasDeparted(index)) {
                worst = Math.max(worst, peerTiming.getRoundTripMillis(this.roster.getParticipant(index).getPeer()));
            }
        }

        return worst;
    }


    /**
     * Reports the local tick to the other participants.
     *
     * @param present the next new tick the local machine runs
     */
    void reportTick(int present) {
        PeerTiming peerTiming = this.timing;

        if (peerTiming != null) {
            peerTiming.setLocalTick(present);
        }
    }

    /**
     * Tests whether the session holds its next new tick, and counts the hold.
     *
     * @param present the next new tick the local machine runs
     * @return {@code true} if the session holds the tick, {@code false} otherwise
     */
    boolean isHolding(int present) {
        PeerTiming peerTiming = this.timing;
        int advantage = Integer.MIN_VALUE;

        if (peerTiming != null) {
            for (int index = 0; index < this.roster.getCount(); index++) {
                LockstepPeer peer = this.roster.getParticipant(index).getPeer();

                if (index == this.roster.getLocalIndex() || this.departures.hasDeparted(index)) {
                    continue;
                }

                int remoteTick = peerTiming.getRemoteTick(peer);

                if (remoteTick != PeerTiming.UNKNOWN_TICK) {
                    advantage = Math.max(advantage, (present - remoteTick - peerTiming.getRemoteAdvantage(peer)) / 2);
                }
            }
        }

        this.tickAdvantage = advantage == Integer.MIN_VALUE ? 0 : advantage;

        if (this.tickAdvantage < THRESHOLD || present - this.lastHeldTick < SPACING) {
            return false;
        }

        this.lastHeldTick = present;
        this.holdCount++;

        return true;
    }
}
