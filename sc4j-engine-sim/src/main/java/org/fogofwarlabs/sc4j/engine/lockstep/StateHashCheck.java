package org.fogofwarlabs.sc4j.engine.lockstep;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.command.CommandInput;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Compares the state hash a received turn of the engine format ({@link CommandTurn}) carries with the local state hash of its tick: the
 * {@link SyncCheck} of the engine sessions. The check keeps the latest local state hashes by tick ({@link #record}) for the turns that come
 * back with older hashes; a turn whose tick is no longer or not yet kept is a mismatch. A session that decoded the turn already checks its
 * hash directly ({@link #check(LockstepPeer, int, long)}).
 */
public final class StateHashCheck implements SyncCheck {
    private final int @NotNull [] ticks;
    private final long @NotNull [] hashes;
    private final @NotNull CommandInput input;

    private int count;
    private int next;

    /**
     * Creates a {@link StateHashCheck} instance without local state hash.
     *
     * @param capacity the local state hashes kept, at least {@code 1}
     * @throws IllegalArgumentException if the capacity is below {@code 1}
     */
    public StateHashCheck(int capacity) {
        if (capacity < 1) {
            throw Exceptions.newIllegalArgumentException("Invalid state hash history capacity: {0}", capacity);
        }

        this.ticks  = new int[capacity];
        this.hashes = new long[capacity];
        this.input  = new CommandInput();

        this.count = 0;
        this.next  = 0;
    }

    /**
     * Records the local state hash of a tick; the oldest kept hash makes room once the check holds its capacity.
     *
     * @param tick the tick the hash belongs to
     * @param hash the local state hash after the tick
     */
    public void record(int tick, long hash) {
        this.ticks[this.next]  = tick;
        this.hashes[this.next] = hash;

        this.next  = (this.next + 1) % this.ticks.length;
        this.count = Math.min(this.count + 1, this.ticks.length);
    }

    /**
     * Checks one received turn: reads the state hash its header carries and compares it ({@link #check(LockstepPeer, int, long)}).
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
     * Checks a state hash a participant sent with the local state hash of its tick.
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

    private int find(int tick) {
        for (int index = 0; index < this.count; index++) {
            if (this.ticks[index] == tick) {
                return index;
            }
        }

        return -1;
    }
}
