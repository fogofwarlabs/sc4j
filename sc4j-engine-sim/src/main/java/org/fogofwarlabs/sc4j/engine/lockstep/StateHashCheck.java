package org.fogofwarlabs.sc4j.engine.lockstep;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.command.CommandInput;
import org.fogofwarlabs.sc4j.engine.simulation.StatePart;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Compares the state hash a received turn of the engine format ({@link CommandTurn}) carries with this machine's state hash of its tick: the
 * {@link SyncCheck} of the engine sessions. The check keeps this machine's latest state hashes by tick ({@link #record}); a turn whose tick is
 * not kept is a mismatch. A saved state of the game includes the kept hashes ({@link StatePart}).
 */
public final class StateHashCheck implements SyncCheck, StatePart {
    private final int @NotNull [] ticks;
    private final long @NotNull [] hashes;

    private final @NotNull CommandInput input;

    private int count;
    private int next;

    /**
     * Creates a {@link StateHashCheck} instance without a recorded state hash.
     *
     * @param capacity the number of this machine's state hashes kept, at least {@code 1}
     * @throws IllegalArgumentException if the capacity is below {@code 1}
     */
    public StateHashCheck(int capacity) {
        if (capacity < 1) {
            throw Exceptions.newIllegalArgumentException("Invalid state hash history capacity: {0}", capacity);
        }

        this.ticks  = new int[capacity];
        this.hashes = new long[capacity];

        this.input = new CommandInput();

        this.count = 0;
        this.next  = 0;
    }

    /**
     * Records this machine's state hash of a tick, replacing the oldest kept hash once the capacity is reached.
     *
     * @param tick the tick the hash belongs to
     * @param hash this machine's state hash after the tick
     */
    public void record(int tick, long hash) {
        this.ticks[this.next]  = tick;
        this.hashes[this.next] = hash;

        this.next  = (this.next + 1) % this.ticks.length;
        this.count = Math.min(this.count + 1, this.ticks.length);
    }

    /**
     * Checks one received turn: the state hash its header carries ({@link #check(LockstepPeer, int, long)}).
     *
     * @param turn the received turn
     * @return what did not match, or {@code null} if the turn matches or carries no sync value
     */
    @Override
    public @Nullable SyncMismatch check(@NotNull PeerTurn turn) {
        byte[] bytes = turn.getTurn();
        CommandInput header = this.input.reset(bytes, 0, bytes.length);
        int tick;
        long hash;

        try {
            if ((header.readUnsignedByte() & CommandTurn.STATE_HASH_FLAG) == 0) {
                return null;
            }

            tick = header.readInt();
            hash = header.readUnsigned(CommandTurn.STATE_HASH_BYTES);
        } catch (IOException exception) {
            return SyncMismatch.ofUnreadableValue(turn.getPeer(), bytes, "the turn ends in its state hash");
        }

        return this.check(turn.getPeer(), tick, hash);
    }

    /**
     * Checks a state hash a participant sent against this machine's state hash of its tick.
     *
     * @param peer the sending participant
     * @param tick the tick the hash belongs to
     * @param hash the sent state hash
     * @return what did not match, or {@code null} if the hashes match
     */
    public @Nullable SyncMismatch check(@NotNull LockstepPeer peer, int tick, long hash) {
        int index = this.find(tick);

        if (index < 0) {
            return SyncMismatch.ofNoLocalValue(peer, tick, hash);
        }

        if (this.hashes[index] != hash) {
            return SyncMismatch.ofDifferentValue(peer, tick, this.hashes[index], hash);
        }

        return null;
    }

    /**
     * Saves the current values, between two ticks.
     * <p>
     * Saves the kept state hashes.
     *
     * @return the saved values
     */
    @Override
    public StatePart.@NotNull SavedValues saveValues() {
        int[] savedTicks = this.ticks.clone();
        long[] savedHashes = this.hashes.clone();
        int savedCount = this.count;
        int savedNext = this.next;

        return () -> {
            System.arraycopy(savedTicks, 0, this.ticks, 0, savedTicks.length);
            System.arraycopy(savedHashes, 0, this.hashes, 0, savedHashes.length);

            this.count = savedCount;
            this.next  = savedNext;
        };
    }

    private int find(int tick) {
        for (int index = 0; index < this.count; index++) {
            if (this.ticks[index] == tick) {
                return index;
            }
        }

        return -1;
    }
}
