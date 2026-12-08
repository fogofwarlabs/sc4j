package org.fogofwarlabs.sc4j.engine.lockstep;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * Tracks the participants a lockstep session waits for at its all-turns barrier, the engine standard {@link WaitingState}: who is awaited and
 * since when, which ones are overdue, the time until the first overdue one is dropped, and the drops a person requested. The transport that
 * owns the state updates it at every receive that misses a turn, with the time of its clock in milliseconds, and drops the participants that
 * are due ({@link #takeDueDrops()}). How a client presents the wait (a dialog, its countdown) is the client's.
 * <p>
 * The countdown of an overdue participant runs from its overdue time to its drop time. At every update while a participant is overdue the
 * state asks its {@link WaitPolicy} whether the countdown holds; while it holds, the time since the previous update does not count towards
 * the drop of the overdue participants, so the countdown keeps its value. A person may request the drop of an overdue participant whether
 * the countdown holds or not ({@link #requestDrop}).
 * <p>
 * The state takes the connection state of each participant from its transport ({@link #WaitingPeers(long, long, Function)}); without one every
 * participant is {@link ConnectionState#CONNECTED}.
 */
public final class WaitingPeers implements WaitingState {
    /**
     * Holds one awaited participant.
     */
    private static final class Waiting {
        private final @NotNull LockstepPeer peer;
        private final long since;

        private long heldMillis;
        private boolean dropRequested;

        private Waiting(@NotNull LockstepPeer peer, long since) {
            this.peer  = peer;
            this.since = since;

            this.heldMillis    = 0L;
            this.dropRequested = false;
        }
    }

    private final long overdueMillis;
    private final long dropMillis;
    private final @NotNull Function<@NotNull LockstepPeer, @NotNull ConnectionState> connections;

    private @NotNull WaitPolicy policy;

    private final @NotNull List<@NotNull Waiting> waiting;
    private long updateTime;

    /**
     * Creates a {@link WaitingPeers} instance that awaits nobody, whose participants are all {@link ConnectionState#CONNECTED}.
     *
     * @param overdueMillis the time after which an awaited participant is overdue, {@code 0} or more
     * @param dropMillis    the time after which an awaited participant is dropped, at least the overdue time
     * @throws IllegalArgumentException if a time is negative or the drop time is below the overdue time
     */
    public WaitingPeers(long overdueMillis, long dropMillis) {
        this(overdueMillis, dropMillis, peer -> ConnectionState.CONNECTED);
    }

    /**
     * Creates a {@link WaitingPeers} instance that awaits nobody.
     *
     * @param overdueMillis the time after which an awaited participant is overdue, {@code 0} or more
     * @param dropMillis    the time after which an awaited participant is dropped, at least the overdue time
     * @param connections   the state of the connection to each participant, as the transport's network tells it
     * @throws IllegalArgumentException if a time is negative or the drop time is below the overdue time
     */
    public WaitingPeers(long overdueMillis, long dropMillis, @NotNull Function<@NotNull LockstepPeer, @NotNull ConnectionState> connections) {
        if (overdueMillis < 0L || dropMillis < overdueMillis) {
            throw Exceptions.newIllegalArgumentException("Invalid waiting times: overdue after {0} ms, dropped after {1} ms.",
                                                         overdueMillis, dropMillis);
        }

        this.overdueMillis = overdueMillis;
        this.dropMillis    = dropMillis;
        this.connections   = connections;

        this.policy = WaitPolicy.NEVER_HOLDS;

        this.waiting    = new ArrayList<>();
        this.updateTime = 0L;
    }

    /**
     * @return the time after which an awaited participant is overdue
     */
    public long getOverdueMillis() {
        return this.overdueMillis;
    }

    /**
     * @return the time after which an awaited participant is dropped, without the time its countdown held
     */
    public long getDropMillis() {
        return this.dropMillis;
    }

    /**
     * @return {@code true} if the barrier awaits a participant, {@code false} otherwise
     */
    @Override
    public boolean isWaiting() {
        return !this.waiting.isEmpty();
    }

    /**
     * @return the awaited participants in the order they were first awaited
     */
    @Override
    public @NotNull List<@NotNull LockstepPeer> getAwaitedPeers() {
        List<LockstepPeer> peers = new ArrayList<>(this.waiting.size());

        for (Waiting entry : this.waiting) {
            peers.add(entry.peer);
        }

        return peers;
    }

    /**
     * @return the awaited participants that were overdue at the latest update, in the order they were first awaited
     */
    @Override
    public @NotNull List<@NotNull LockstepPeer> getOverduePeers() {
        List<LockstepPeer> peers = new ArrayList<>(this.waiting.size());

        for (Waiting entry : this.waiting) {
            if (this.isOverdue(entry)) {
                peers.add(entry.peer);
            }
        }

        return peers;
    }

    /**
     * Returns the countdown of the wait: the time until the overdue participants are dropped, or until a person may drop them for a transport
     * that drops only on a person's request.
     *
     * @return the time in milliseconds, {@code 0} or more, or {@code -1} while no countdown runs (no participant is overdue)
     * @implSpec The time from the latest update until the first overdue participant is dropped: its drop time less the time it waited, without
     *         the time its countdown held.
     */
    @Override
    public long getCountdownMillis() {
        long countdown = -1L;

        for (Waiting entry : this.waiting) {
            if (this.isOverdue(entry)) {
                long remaining = Math.max(0L, this.dropMillis - this.getCountedMillis(entry));

                countdown = countdown < 0L ? remaining : Math.min(countdown, remaining);
            }
        }

        return countdown;
    }

    /**
     * @param peer an awaited participant
     * @return the state of the connection to the participant, {@link ConnectionState#CONNECTED} for a transport that cannot tell
     */
    @Override
    public @NotNull ConnectionState getConnectionState(@NotNull LockstepPeer peer) {
        return this.connections.apply(peer);
    }

    /**
     * @return the policy that may hold the countdown, by default {@link WaitPolicy#NEVER_HOLDS}
     */
    @Override
    public @NotNull WaitPolicy getWaitPolicy() {
        return this.policy;
    }

    /**
     * Sets the policy that may hold the countdown, from the next update of the state on.
     *
     * @param policy the policy
     */
    @Override
    public void setWaitPolicy(@NotNull WaitPolicy policy) {
        this.policy = policy;
    }


    /**
     * Updates the awaited participants after a receive that missed a turn: a participant awaited before keeps its start, a new one starts
     * now, and one no longer missing is no longer awaited.
     *
     * @param awaited the participants the receive missed
     * @param now     the time of the transport's clock
     */
    public void update(@NotNull List<@NotNull LockstepPeer> awaited, long now) {
        this.update(awaited, now, now);
    }

    /**
     * Updates the awaited participants after a receive that missed a turn, for a transport that counts the wait of its barrier from an
     * earlier time (for example its last receive that took every turn): a participant awaited before keeps its start, a new one starts at
     * the wait's start, and one no longer missing is no longer awaited. While a participant is overdue the state asks its policy whether the
     * countdown holds; a held countdown does not count the time since the previous update.
     *
     * @param awaited   the participants the receive missed
     * @param waitStart the time of the transport's clock from which a newly awaited participant counts, at most {@code now}
     * @param now       the time of the transport's clock
     */
    public void update(@NotNull List<@NotNull LockstepPeer> awaited, long waitStart, long now) {
        long previous = this.updateTime;

        this.waiting.removeIf(entry -> !awaited.contains(entry.peer));

        for (LockstepPeer peer : awaited) {
            if (this.find(peer) == null) {
                this.waiting.add(new Waiting(peer, waitStart));
            }
        }

        this.updateTime = now;

        if (!this.hasOverduePeer() || !this.policy.holdsCountdown(this, now - this.getWaitStart())) {
            return;
        }

        for (Waiting entry : this.waiting) {
            if (this.isOverdue(entry)) {
                entry.heldMillis += now - Math.max(previous, entry.since + this.overdueMillis);
            }
        }
    }

    /**
     * Ends the waiting after a receive that took every turn.
     */
    public void clear() {
        this.waiting.clear();
    }

    /**
     * Requests the drop of an overdue participant before its drop time, on a person's request; the transport drops it at its next receive.
     *
     * @param peer the participant
     * @return {@code true} if the participant is overdue and will be dropped, {@code false} otherwise
     */
    @Override
    public boolean requestDrop(@NotNull LockstepPeer peer) {
        Waiting entry = this.find(peer);

        if (entry == null || !this.isOverdue(entry)) {
            return false;
        }

        entry.dropRequested = true;

        return true;
    }

    /**
     * Takes the participants that are due to be dropped at the latest update: awaited for the drop time without the time their countdown held,
     * or overdue with a requested drop. They are no longer awaited afterwards.
     *
     * @return the participants to drop, in the order they were first awaited
     */
    public @NotNull List<@NotNull LockstepPeer> takeDueDrops() {
        List<LockstepPeer> due = new ArrayList<>();

        for (Waiting entry : this.waiting) {
            if (entry.dropRequested || this.getCountedMillis(entry) >= this.dropMillis) {
                due.add(entry.peer);
            }
        }

        this.waiting.removeIf(entry -> due.contains(entry.peer));

        return due;
    }

    private boolean hasOverduePeer() {
        for (Waiting entry : this.waiting) {
            if (this.isOverdue(entry)) {
                return true;
            }
        }

        return false;
    }

    private boolean isOverdue(@NotNull Waiting entry) {
        return this.updateTime - entry.since >= this.overdueMillis;
    }

    /**
     * Returns the time an awaited participant waited at the latest update without the time its countdown held.
     */
    private long getCountedMillis(@NotNull Waiting entry) {
        return this.updateTime - entry.since - entry.heldMillis;
    }

    /**
     * Returns the start of the wait: the earliest start of an awaited participant.
     */
    private long getWaitStart() {
        long start = this.updateTime;

        for (Waiting entry : this.waiting) {
            start = Math.min(start, entry.since);
        }

        return start;
    }

    private @Nullable Waiting find(@NotNull LockstepPeer peer) {
        for (Waiting entry : this.waiting) {
            if (entry.peer == peer) {
                return entry;
            }
        }

        return null;
    }
}
