package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.engine.lockstep.*;
import org.fogofwarlabs.sc4j.engine.simulation.HashSchedule;
import org.fogofwarlabs.sc4j.engine.simulation.TickHashListener;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;

/**
 * Exchanges the state hashes of a network session: the session records the local hash of each final tick of its {@link HashSchedule}
 * ({@link #record}), the hash exchange puts it on the outgoing turns and compares the hash every received turn carries with the local hash of
 * the same tick ({@link #check}), once per participant and hash tick. A received hash of a tick whose local hash is not recorded yet waits for
 * it. The hashes are the shared state hashes of the one hash point of the engine, the state between ticks before the tick's commands
 * ({@link org.fogofwarlabs.sc4j.engine.simulation.Simulation#computeSharedTickHash()}): they leave out the parts of the game whose state follows
 * the local machine.
 * <p>
 * Mismatches are counted and reported by the exchange's {@link DesyncMonitor}; a listener ({@link #setHashListener}) hears every recorded
 * local hash.
 */
public final class HashExchange {
    private static final int INITIAL_PENDING_CAPACITY = 4;

    private final @NotNull SessionRoster roster;
    private final @NotNull HashSchedule schedule;
    private final @NotNull CommandTurnWriter outgoing;

    private final @NotNull StateHashCheck check;
    private final @NotNull DesyncMonitor monitor;

    private final int @NotNull [] checkedTicks;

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
     * @param capacity       the local state hashes kept for the received ones that come back late, at least {@code 1}
     * @param outgoing       the writer of the local participant's outgoing turns, which carry the latest local hash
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

        this.checkedTicks = new int[roster.getCount()];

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
     * @return the tick of the latest recorded local hash, {@code 0} before the first
     */
    public int getLatestTick() {
        return this.latestTick;
    }

    /**
     * Sets the listener of the recorded local hashes: it hears each hash of a final tick of the schedule once, in tick order.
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
     * Records the local state hash of a final hash tick: the outgoing turns carry it from now on, the listener hears it, and the received hashes
     * that waited for it are checked.
     *
     * @param tick        the hash tick, in increasing order
     * @param hash        the local state hash of the tick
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
     * Checks the state hash a decoded received turn carries, once per participant and hash tick: at once if the local hash of its tick is
     * recorded, otherwise when it is.
     *
     * @param input       the decoded received turn
     * @param currentTick the tick about to run, which the desync listener hears
     */
    public void check(@NotNull CommandTurn input, int currentTick) {
        int index = this.roster.indexOf(input.getPeer());
        int hashTick = input.getHashTick();

        if (!input.hasStateHash() || index < 0 || hashTick <= this.checkedTicks[index]) {
            return;
        }

        this.checkedTicks[index] = hashTick;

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

    private void compare(@NotNull LockstepPeer peer, int tick, long hash, int currentTick) {
        SyncMismatch mismatch = this.check.check(peer, tick, hash);

        if (mismatch != null) {
            this.monitor.report(mismatch, currentTick);
        }
    }
}
