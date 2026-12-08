package org.fogofwarlabs.sc4j.engine.lockstep;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * Tracks the participants a lockstep session waits for at its all-turns barrier; the engine standard {@link WaitingState}. The transport that
 * owns the state updates it at every receive that misses a turn, with the time of its clock in milliseconds, and drops the participants that
 * are due ({@link #takeDueDrops()}).
 * <p>
 * The {@link WaitingTimes} decide the times of each participant by its current connection state. They count from the time it was first
 * awaited. While the {@link WaitPolicy} holds the countdowns, the time since the previous update does not count. A person's drop request does
 * not depend on the policy ({@link #requestDrop}).
 * <p>
 * The connection state of each participant comes from the transport ({@link #WaitingPeers(WaitingTimes, Function)}); without one every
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

    private final @NotNull WaitingTimes times;
    private final @NotNull Function<@NotNull LockstepPeer, @NotNull ConnectionState> connections;

    private @NotNull WaitPolicy policy;

    private final @NotNull List<@NotNull Waiting> waiting;
    private long updateTime;

    /**
     * Creates a {@link WaitingPeers} instance that awaits nobody, whose participants are all {@link ConnectionState#CONNECTED}.
     *
     * @param times the times of the wait
     */
    public WaitingPeers(@NotNull WaitingTimes times) {
        this(times, peer -> ConnectionState.CONNECTED);
    }

    /**
     * Creates a {@link WaitingPeers} instance that awaits nobody.
     *
     * @param times       the times of the wait
     * @param connections the state of the connection to each participant, as the transport's network tells it
     */
    public WaitingPeers(@NotNull WaitingTimes times, @NotNull Function<@NotNull LockstepPeer, @NotNull ConnectionState> connections) {
        this.times       = times;
        this.connections = connections;

        this.policy = WaitPolicy.NEVER_HOLDS;

        this.waiting    = new ArrayList<>();
        this.updateTime = 0L;
    }

    /**
     * @return the times of the wait
     */
    public @NotNull WaitingTimes getTimes() {
        return this.times;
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
     * Returns the time from the latest update until a person may drop a participant: until its drop request time by its connection state,
     * without the time its countdown held.
     *
     * @param peer an awaited participant
     * @return the time in milliseconds, {@code 0} while a person may drop it, or {@link #NO_COUNTDOWN} while it is not overdue
     */
    @Override
    public long getDropRequestCountdownMillis(@NotNull LockstepPeer peer) {
        Waiting entry = this.find(peer);

        if (entry == null || !this.isOverdue(entry)) {
            return NO_COUNTDOWN;
        }

        return Math.max(this.times.getDropRequestMillis(this.connections.apply(peer)) - this.getCountedMillis(entry), 0L);
    }

    /**
     * Returns the time from the latest update until a participant is dropped by itself: until its drop time by its connection state, without
     * the time its countdown held.
     *
     * @param peer an awaited participant
     * @return the time in milliseconds, {@code 0} or more, or {@link #NO_COUNTDOWN} while it is not overdue or its drop time is
     *         {@link WaitingTimes#NEVER}
     */
    @Override
    public long getDropCountdownMillis(@NotNull LockstepPeer peer) {
        Waiting entry = this.find(peer);
        long dropMillis = this.times.getDropMillis(this.connections.apply(peer));

        if (entry == null || !this.isOverdue(entry) || dropMillis == WaitingTimes.NEVER) {
            return NO_COUNTDOWN;
        }

        return Math.max(dropMillis - this.getCountedMillis(entry), 0L);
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
                entry.heldMillis += now - Math.max(previous, entry.since + this.times.getOverdueMillis());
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
     * Requests the drop of an overdue participant on a person's request; the transport drops it at its next receive.
     *
     * @param peer the participant
     * @return {@code true} if the participant will be dropped, {@code false} if a person may not drop it now ({@link #canRequestDrop})
     */
    @Override
    public boolean requestDrop(@NotNull LockstepPeer peer) {
        Waiting entry = this.find(peer);

        if (entry == null || !this.canRequestDrop(peer)) {
            return false;
        }

        entry.dropRequested = true;

        return true;
    }

    /**
     * Takes the participants that are due to be dropped at the latest update: awaited for the drop time of their connection state without the
     * time their countdown held, or overdue with a requested drop. They are no longer awaited afterwards.
     *
     * @return the participants to drop, in the order they were first awaited
     */
    public @NotNull List<@NotNull LockstepPeer> takeDueDrops() {
        List<LockstepPeer> due = new ArrayList<>();

        for (Waiting entry : this.waiting) {
            long dropMillis = this.times.getDropMillis(this.connections.apply(entry.peer));

            if (entry.dropRequested || dropMillis != WaitingTimes.NEVER && this.getCountedMillis(entry) >= dropMillis) {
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
        return this.updateTime - entry.since >= this.times.getOverdueMillis();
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
