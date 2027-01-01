package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.lockstep.*;
import org.fogofwarlabs.sc4j.engine.simulation.HashSchedule;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.StatePart;
import org.fogofwarlabs.sc4j.engine.simulation.TickHashListener;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;

/**
 * Exchanges the state hashes of a network session. The session records this machine's hash of each final tick of its {@link HashSchedule}
 * ({@link #record}); the exchange puts it on the outgoing turns and compares each received hash with this machine's hash of the same tick
 * ({@link #check}), once per participant and hash tick. A received hash waits until this machine's hash of its tick is recorded. The hashes are
 * shared state hashes ({@link Simulation#computeSharedTickHash()}).
 * <p>
 * The {@link DesyncMonitor} counts and reports desyncs; a listener ({@link #setHashListener}) hears every recorded hash of this machine.
 */
public final class HashExchange implements StatePart {
    private static final int INITIAL_PENDING_CAPACITY = 4;

    private final @NotNull SessionRoster roster;
    private final @NotNull HashSchedule schedule;
    private final @NotNull CommandTurnWriter outgoing;

    private final @NotNull StateHashCheck check;
    private final @NotNull DesyncMonitor monitor;

    private final int @NotNull [] receivedTicks;

    private @NotNull LockstepPeer @NotNull [] pendingPeers;
    private int @NotNull [] pendingTicks;
    private long @NotNull [] pendingHashes;
    private int pendingCount;

    private int latestTick;

    private @Nullable TickHashListener hashListener;

    /**
     * Creates a {@link HashExchange} instance without recorded hash.
     *
     * @param roster         the participants of the session
     * @param schedule       the ticks whose state hashes the participants exchange
     * @param capacity       the number of this machine's state hashes kept for received hashes that arrive late, at least {@code 1}
     * @param outgoing       the writer of this machine's outgoing turns
     * @param desyncListener the receiver of detected desyncs, or {@code null} to only count them
     * @throws IllegalArgumentException if the capacity is below {@code 1}
     */
    public HashExchange(@NotNull SessionRoster roster, @NotNull HashSchedule schedule, int capacity, @NotNull CommandTurnWriter outgoing,
                        @Nullable DesyncListener desyncListener) {
        this.roster   = roster;
        this.schedule = schedule;
        this.outgoing = outgoing;

        this.check   = new StateHashCheck(capacity);
        this.monitor = new DesyncMonitor(this.check, desyncListener);

        this.receivedTicks = new int[roster.getCount()];

        this.pendingPeers  = new LockstepPeer[INITIAL_PENDING_CAPACITY];
        this.pendingTicks  = new int[INITIAL_PENDING_CAPACITY];
        this.pendingHashes = new long[INITIAL_PENDING_CAPACITY];
        this.pendingCount  = 0;

        this.latestTick = 0;

        this.hashListener = null;
    }

    /**
     * @return the ticks whose state hashes the participants exchange
     */
    public @NotNull HashSchedule getSchedule() {
        return this.schedule;
    }

    /**
     * @return the desync detection of the received state hashes
     */
    public @NotNull DesyncMonitor getDesyncMonitor() {
        return this.monitor;
    }

    /**
     * @return the tick of this machine's latest recorded hash, {@code 0} before the first
     */
    public int getLatestTick() {
        return this.latestTick;
    }

    /**
     * Returns the tick of the latest hash that a participant sent.
     *
     * @param peer the participant
     * @return the largest tick of the hashes received from the participant, {@code 0} before the first
     * @throws IllegalArgumentException if the participant takes no part in the session
     */
    public int getReceivedTick(@NotNull LockstepPeer peer) {
        int index = this.roster.indexOf(peer);

        if (index < 0) {
            throw Exceptions.newIllegalArgumentException("{0} takes no part in the session.", peer);
        }

        return this.receivedTicks[index];
    }

    /**
     * Sets the listener of this machine's recorded hashes, which hears each hash once, in tick order.
     *
     * @param listener the listener, or {@code null} for none
     */
    public void setHashListener(@Nullable TickHashListener listener) {
        this.hashListener = listener;
    }


    /**
     * Tests whether the session records the hash of a tick.
     *
     * @param tick the tick
     * @return {@code true} if the tick is a hash tick of the schedule, {@code false} otherwise
     */
    public boolean isHashTick(int tick) {
        return this.schedule.isHashTick(tick);
    }

    /**
     * Records this machine's state hash of a final hash tick: sets it on the outgoing turns, hands it to the listener and checks the received
     * hashes that waited for it.
     *
     * @param tick        the hash tick, in increasing order
     * @param hash        this machine's state hash of the tick
     * @param currentTick the tick about to run, which the desync listener hears
     */
    public void record(int tick, long hash, int currentTick) {
        TickHashListener listener = this.hashListener;

        this.check.record(tick, hash);
        this.outgoing.setStateHash(tick, hash);
        this.latestTick = tick;

        if (listener != null) {
            listener.onTickHash(tick, hash);
        }

        int kept = 0;

        for (int index = 0; index < this.pendingCount; index++) {
            if (this.pendingTicks[index] <= tick) {
                this.compare(this.pendingPeers[index], this.pendingTicks[index], this.pendingHashes[index], currentTick);
            } else {
                this.pendingPeers[kept]  = this.pendingPeers[index];
                this.pendingTicks[kept]  = this.pendingTicks[index];
                this.pendingHashes[kept] = this.pendingHashes[index];
                kept++;
            }
        }

        this.pendingCount = kept;
    }

    /**
     * Checks the state hash of a decoded received turn, once per participant and hash tick: at once if this machine's hash of its tick is
     * recorded, otherwise when it is.
     *
     * @param input       the decoded received turn
     * @param currentTick the tick about to run, which the desync listener hears
     */
    public void check(@NotNull CommandTurn input, int currentTick) {
        int index = this.roster.indexOf(input.getPeer());
        int hashTick = input.getHashTick();

        if (!input.hasStateHash() || index < 0 || hashTick <= this.receivedTicks[index]) {
            return;
        }

        this.receivedTicks[index] = hashTick;

        if (hashTick <= this.latestTick) {
            this.compare(input.getPeer(), hashTick, input.getStateHash(), currentTick);

            return;
        }

        if (this.pendingCount == this.pendingTicks.length) {
            int capacity = this.pendingTicks.length * 2;

            this.pendingPeers  = Arrays.copyOf(this.pendingPeers, capacity);
            this.pendingTicks  = Arrays.copyOf(this.pendingTicks, capacity);
            this.pendingHashes = Arrays.copyOf(this.pendingHashes, capacity);
        }

        this.pendingPeers[this.pendingCount]  = input.getPeer();
        this.pendingTicks[this.pendingCount]  = hashTick;
        this.pendingHashes[this.pendingCount] = input.getStateHash();
        this.pendingCount++;
    }

    /**
     * Saves the current values, between two ticks.
     * <p>
     * Saves the kept hashes of this machine, the received hashes that wait and the latest received tick of each participant. The number of desyncs
     * is not saved.
     *
     * @return the saved values
     */
    @Override
    public StatePart.@NotNull SavedValues saveValues() {
        StatePart.SavedValues savedCheck = this.check.saveValues();
        int[] savedReceivedTicks = this.receivedTicks.clone();
        int savedCount = this.pendingCount;
        LockstepPeer[] savedPeers = Arrays.copyOf(this.pendingPeers, savedCount);
        int[] savedTicks = Arrays.copyOf(this.pendingTicks, savedCount);
        long[] savedHashes = Arrays.copyOf(this.pendingHashes, savedCount);
        int savedLatest = this.latestTick;

        return () -> {
            savedCheck.restore();

            System.arraycopy(savedReceivedTicks, 0, this.receivedTicks, 0, savedReceivedTicks.length);

            System.arraycopy(savedPeers, 0, this.pendingPeers, 0, savedCount);
            System.arraycopy(savedTicks, 0, this.pendingTicks, 0, savedCount);
            System.arraycopy(savedHashes, 0, this.pendingHashes, 0, savedCount);
            this.pendingCount = savedCount;

            this.latestTick = savedLatest;
        };
    }

    private void compare(@NotNull LockstepPeer peer, int tick, long hash, int currentTick) {
        SyncMismatch mismatch = this.check.check(peer, tick, hash);

        if (mismatch != null) {
            this.monitor.report(mismatch, currentTick);
        }
    }
}
