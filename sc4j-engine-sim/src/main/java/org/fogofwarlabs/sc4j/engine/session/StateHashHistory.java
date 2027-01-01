package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.state.StateHashBreakdown;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Keeps the latest state hashes of this machine that a {@link HashExchange} recorded, each with the breakdown of the state it was taken at
 * ({@link Game#computeSharedStateHashBreakdown()}), for a desync report.
 * <p>
 * Once attached ({@link #attach}), a run of a hash tick that is not recorded yet captures the breakdown of the state before the tick's commands,
 * the point of the tick's state hash; a later run of the same tick replaces it. A recorded hash takes the last breakdown captured for its tick,
 * or the breakdown of the game's current state when the game is at the tick. Any other hash keeps none. The history is not thread-safe; its
 * entries are immutable.
 */
public final class StateHashHistory {
    private static final int NO_TICK = -1;

    /**
     * Holds one recorded state hash of this machine.
     */
    public static final class Entry {
        private final int tick;
        private final long hash;
        private final @Nullable StateHashBreakdown breakdown;

        /**
         * Creates an {@link Entry} instance.
         *
         * @param tick      the tick of the hash
         * @param hash      this machine's shared state hash of the tick
         * @param breakdown the breakdown of the tick's state, or {@code null} for none
         */
        Entry(int tick, long hash, @Nullable StateHashBreakdown breakdown) {
            this.tick      = tick;
            this.hash      = hash;
            this.breakdown = breakdown;
        }

        /**
         * @return the tick of the hash
         */
        public int getTick() {
            return this.tick;
        }

        /**
         * @return this machine's shared state hash of the tick
         */
        public long getHash() {
            return this.hash;
        }

        /**
         * @return the breakdown of the tick's state, or {@code null} for none
         */
        public @Nullable StateHashBreakdown findBreakdown() {
            return this.breakdown;
        }
    }

    /**
     * Holds a captured breakdown that waits for the hash of its tick; a free capture has the tick {@link #NO_TICK} and no breakdown.
     */
    private static final class Capture {
        private int tick;
        private @Nullable StateHashBreakdown breakdown;

        private Capture() {
            this.tick      = NO_TICK;
            this.breakdown = null;
        }
    }


    private final @Nullable Entry @NotNull [] entries;
    private int entryCount;
    private int nextEntry;
    private int recordedTick;

    private final @NotNull Capture @NotNull [] captures;
    private int nextCapture;

    /**
     * Creates a {@link StateHashHistory} instance without hashes.
     *
     * @param capacity the number of recorded hashes kept, at least {@code 1}; as many captured breakdowns wait for their hash
     * @throws IllegalArgumentException if the capacity is below {@code 1}
     */
    public StateHashHistory(int capacity) {
        if (capacity < 1) {
            throw Exceptions.newIllegalArgumentException("Invalid state hash history capacity: {0}", capacity);
        }

        this.entries      = new Entry[capacity];
        this.entryCount   = 0;
        this.nextEntry    = 0;
        this.recordedTick = NO_TICK;

        this.captures    = new Capture[capacity];
        this.nextCapture = 0;

        for (int index = 0; index < capacity; index++) {
            this.captures[index] = new Capture();
        }
    }

    /**
     * @return the recorded hashes kept, oldest first
     */
    public @NotNull List<@NotNull Entry> getEntries() {
        List<Entry> copied = new ArrayList<>(this.entryCount);
        int first = (this.nextEntry - this.entryCount + this.entries.length) % this.entries.length;

        for (int index = 0; index < this.entryCount; index++) {
            copied.add(this.entries[(first + index) % this.entries.length]);
        }

        return copied;
    }


    /**
     * Attaches the history to a session's simulation and hash exchange: it becomes the simulation's hash point listener at the exchange's hash
     * ticks ({@link Simulation#setHashPointListener}), which captures the breakdowns, and the exchange's hash listener
     * ({@link HashExchange#setHashListener}), which records the hashes. The breakdowns take the shared state hash of the tick from the simulation
     * ({@link Simulation#computeSharedTickHashBreakdown()}).
     *
     * @param simulation the simulation the session runs
     * @param hashes     the session's hash exchange
     */
    public void attach(@NotNull Simulation simulation, @NotNull HashExchange hashes) {
        simulation.setHashPointListener(tick -> this.captureBreakdown(tick, simulation::computeSharedTickHashBreakdown), hashes.getSchedule());
        hashes.setHashListener((tick, hash) -> this.record(simulation.getTick(), tick, hash, simulation::computeSharedTickHashBreakdown));
    }

    /**
     * Captures the breakdown of a game's current state as the state of its clock's tick, replacing an earlier capture of the same tick. Does
     * nothing for a tick whose hash or a later one is recorded already. The oldest capture without a recorded hash gives way once the history
     * holds its capacity of them.
     *
     * @param game the game, between ticks
     */
    public void captureBreakdown(@NotNull Game game) {
        this.captureBreakdown(game.getClock().getTick(), game::computeSharedStateHashBreakdown);
    }

    /**
     * Captures the breakdown of the current state at a tick as {@link #captureBreakdown(Game)} does.
     */
    private void captureBreakdown(int tick, @NotNull Supplier<@NotNull StateHashBreakdown> breakdown) {
        if (tick <= this.recordedTick) {
            return;
        }

        Capture capture = this.findCapture(tick);

        if (capture == null) {
            capture          = this.captures[this.nextCapture];
            this.nextCapture = (this.nextCapture + 1) % this.captures.length;
        }

        capture.tick      = tick;
        capture.breakdown = breakdown.get();
    }

    /**
     * Records this machine's state hash of a tick with the last breakdown captured for the tick, which it drops, or without one with the breakdown of
     * the game's current state when the game is at the tick. The oldest recorded hash gives way once the history holds its capacity.
     *
     * @param game the game the hash belongs to, between ticks
     * @param tick the tick of the hash
     * @param hash this machine's shared state hash of the tick
     */
    public void record(@NotNull Game game, int tick, long hash) {
        this.record(game.getClock().getTick(), tick, hash, game::computeSharedStateHashBreakdown);
    }

    /**
     * Records this machine's state hash of a tick as {@link #record(Game, int, long)} does, with the breakdown of the current state at the
     * current tick.
     */
    private void record(int currentTick, int tick, long hash, @NotNull Supplier<@NotNull StateHashBreakdown> currentBreakdown) {
        Capture capture = this.findCapture(tick);
        StateHashBreakdown breakdown = null;

        if (capture != null) {
            breakdown = capture.breakdown;

            capture.tick      = NO_TICK;
            capture.breakdown = null;
        } else if (currentTick == tick) {
            breakdown = currentBreakdown.get();
        }

        this.entries[this.nextEntry] = new Entry(tick, hash, breakdown);

        this.nextEntry    = (this.nextEntry + 1) % this.entries.length;
        this.entryCount   = Math.min(this.entryCount + 1, this.entries.length);
        this.recordedTick = Math.max(this.recordedTick, tick);
    }

    /**
     * Returns the capture of a tick, or {@code null} if the tick has none.
     */
    private @Nullable Capture findCapture(int tick) {
        for (Capture capture : this.captures) {
            if (capture.tick == tick) {
                return capture;
            }
        }

        return null;
    }
}
