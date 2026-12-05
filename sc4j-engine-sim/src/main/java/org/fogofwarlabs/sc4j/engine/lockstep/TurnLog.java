package org.fogofwarlabs.sc4j.engine.lockstep;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;

/**
 * Holds the turns of one participant at one machine by sequence number: the turns held without gap from the first one, the turns that arrived
 * ahead of a missing one (at most {@value #TURNS_AHEAD_LIMIT} past it), and a window of {@value #KEPT_TURNS} turns kept after their receive for
 * the relays of a drop and the reads of tick-stamped inputs. The arrays of forgotten turns up to {@value #RECYCLED_LENGTH_LIMIT} bytes are
 * reused for later turns of the same length ({@link #obtainArray}), so a steady stream of short turns allocates nothing.
 */
public final class TurnLog {
    /**
     * The turns past the next missing one that are kept until the missing one arrives; later ones are not taken.
     */
    public static final int TURNS_AHEAD_LIMIT = 1024;
    /**
     * The turns kept after their receive.
     */
    public static final int KEPT_TURNS = 256;
    /**
     * The longest turn whose array is reused once the turn is forgotten.
     */
    public static final int RECYCLED_LENGTH_LIMIT = 64;
    /**
     * The most arrays of one length kept for reuse.
     */
    private static final int RECYCLED_PER_LENGTH = KEPT_TURNS * 2;

    private final @NotNull List<byte @NotNull []> turns;
    private final @NotNull TreeMap<@NotNull Integer, byte @NotNull []> earlyTurns;

    private final @NotNull List<@NotNull ArrayDeque<byte @NotNull []>> spareArrays;

    private int firstKeptTurn;

    /**
     * Creates a {@link TurnLog} instance without turns.
     */
    public TurnLog() {
        this.turns      = new ArrayList<>();
        this.earlyTurns = new TreeMap<>();

        this.spareArrays = new ArrayList<>(RECYCLED_LENGTH_LIMIT + 1);

        for (int length = 0; length <= RECYCLED_LENGTH_LIMIT; length++) {
            this.spareArrays.add(new ArrayDeque<>());
        }

        this.firstKeptTurn = 0;
    }

    /**
     * @return the number of turns held without gap from the first one: the sequence number of the next missing turn
     */
    public int getHeldTurns() {
        return this.firstKeptTurn + this.turns.size();
    }

    /**
     * @return the sequence number of the oldest turn still kept
     */
    public int getFirstKeptTurn() {
        return this.firstKeptTurn;
    }

    /**
     * Returns a turn held without gap and still kept.
     *
     * @param sequence the sequence number of the turn
     * @return the turn bytes, without copying, or {@code null} if the turn did not arrive or was forgotten
     */
    public byte @Nullable [] getTurn(int sequence) {
        if (sequence < this.firstKeptTurn || sequence >= this.getHeldTurns()) {
            return null;
        }

        return this.turns.get(sequence - this.firstKeptTurn);
    }


    /**
     * Tests whether a turn would be taken: it is not held yet and at most {@value #TURNS_AHEAD_LIMIT} past the next missing one.
     *
     * @param sequence the sequence number of the turn
     * @return {@code true} if the turn would be taken, {@code false} otherwise
     */
    public boolean isExpected(int sequence) {
        int held = this.getHeldTurns();

        return sequence >= held && sequence - held < TURNS_AHEAD_LIMIT;
    }

    /**
     * Returns an array for a turn of a length: a reused array of a forgotten turn, or a new one.
     *
     * @param length the length of the turn
     * @return the array, of exactly that length; its contents are undefined
     */
    public byte @NotNull [] obtainArray(int length) {
        if (length <= RECYCLED_LENGTH_LIMIT) {
            byte[] spare = this.spareArrays.get(length).pollLast();

            if (spare != null) {
                return spare;
            }
        }

        return new byte[length];
    }

    /**
     * Adds a turn: the next missing one is appended with every early turn after it, a later one is kept as early. A turn that is not expected
     * ({@link #isExpected}) or arrived before is ignored and its array reused.
     *
     * @param sequence the sequence number of the turn
     * @param turn     the turn bytes, which the log owns from now on
     */
    public void add(int sequence, byte @NotNull [] turn) {
        if (!this.isExpected(sequence)) {
            this.discard(turn);

            return;
        }

        if (sequence != this.getHeldTurns()) {
            if (this.earlyTurns.putIfAbsent(sequence, turn) != null) {
                this.discard(turn);
            }

            return;
        }

        this.turns.add(turn);

        byte[] next = this.earlyTurns.remove(this.getHeldTurns());

        while (next != null) {
            this.turns.add(next);
            next = this.earlyTurns.remove(this.getHeldTurns());
        }
    }

    /**
     * Drops the early turns at and past a sequence number: the participant has no turn there any more.
     *
     * @param sequence the first sequence number dropped
     */
    public void discardFrom(int sequence) {
        for (byte[] turn : this.earlyTurns.tailMap(sequence).values()) {
            this.discard(turn);
        }

        this.earlyTurns.tailMap(sequence).clear();
    }

    /**
     * Forgets the turns more than {@value #KEPT_TURNS} receives old, in batches, so that the log moves its turns only once in many receives.
     *
     * @param received the receives taken so far
     */
    public void forget(int received) {
        int surplus = received - KEPT_TURNS - this.firstKeptTurn;

        if (surplus < KEPT_TURNS || surplus > this.turns.size()) {
            return;
        }

        List<byte[]> forgotten = this.turns.subList(0, surplus);

        for (byte[] turn : forgotten) {
            this.discard(turn);
        }

        forgotten.clear();
        this.firstKeptTurn += surplus;
    }

    /**
     * Takes back an array of a turn that is not stored, for reuse ({@link #obtainArray}).
     *
     * @param turn the array, which the caller no longer uses
     */
    public void discard(byte @NotNull [] turn) {
        if (turn.length <= RECYCLED_LENGTH_LIMIT) {
            ArrayDeque<byte[]> spare = this.spareArrays.get(turn.length);

            if (spare.size() < RECYCLED_PER_LENGTH) {
                spare.addLast(turn);
            }
        }
    }
}
