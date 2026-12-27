package org.fogofwarlabs.sc4j.engine.trigger;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Holds a fixed number of timers in ticks in arrays of its own: the engine default {@link TriggerTimers}. The elapsed time is the game time in
 * ticks. A timer at {@code 0} has run out or was never set.
 * <p>
 * Determinism contract: the timers change only through {@link #set}, {@link #setPaused} and {@link #countDown}, allocate nothing and are part of
 * the state hash and the snapshot of their trigger system.
 */
public class StandardTriggerTimers implements TriggerTimers, StateHashContributor, SnapshotContributor {
    private final int @NotNull [] remaining;
    private final boolean @NotNull [] paused;

    /**
     * Creates a {@link StandardTriggerTimers} instance with every timer at {@code 0}, none paused.
     *
     * @param count the number of timers, at least {@code 0}
     * @throws IllegalArgumentException if the count is negative
     */
    public StandardTriggerTimers(int count) {
        if (count < 0) {
            throw Exceptions.newIllegalArgumentException("Invalid trigger timer count: {0}", count);
        }

        this.remaining = new int[count];
        this.paused    = new boolean[count];
    }

    /**
     * @return the number of timers
     */
    @Override
    public int getCount() {
        return this.remaining.length;
    }

    /**
     * Returns the time a timer still counts down, in the time unit of the timers.
     * <p>
     * These timers count ticks.
     *
     * @param timer the timer index, {@code 0} up to the count minus one
     * @return the remaining time, {@code 0} for a timer that ran out or was never set
     * @throws IndexOutOfBoundsException if the timer index is out of range
     */
    @Override
    public int get(int timer) {
        return this.remaining[this.checkTimer(timer)];
    }

    /**
     * Sets a timer. A paused timer stays paused.
     *
     * @param timer the timer index, {@code 0} up to the count minus one
     * @param time  the time the timer counts down from, in the time unit of the timers; a negative value counts as {@code 0}
     * @throws IndexOutOfBoundsException if the timer index is out of range
     */
    @Override
    public void set(int timer, int time) {
        this.remaining[this.checkTimer(timer)] = Math.max(0, time);
    }

    /**
     * Checks whether a timer is paused.
     *
     * @param timer the timer index, {@code 0} up to the count minus one
     * @return {@code true} if the timer keeps its time, {@code false} if it counts down
     * @throws IndexOutOfBoundsException if the timer index is out of range
     */
    @Override
    public boolean isPaused(int timer) {
        return this.paused[this.checkTimer(timer)];
    }

    /**
     * Sets whether a timer is paused. A paused timer keeps its time; every timer starts unpaused.
     *
     * @param timer  the timer index, {@code 0} up to the count minus one
     * @param paused whether the timer is paused
     * @throws IndexOutOfBoundsException if the timer index is out of range
     */
    @Override
    public void setPaused(int timer, boolean paused) {
        this.paused[this.checkTimer(timer)] = paused;
    }


    /**
     * Counts every timer that is not paused down by the time of a number of ticks, to {@code 0} at the least.
     *
     * @param ticks the ticks that passed
     */
    @Override
    public void countDown(int ticks) {
        for (int timer = 0; timer < this.remaining.length; timer++) {
            if (!this.paused[timer]) {
                this.remaining[timer] = Math.max(0, this.remaining[timer] - ticks);
            }
        }
    }

    /**
     * Mixes this part of the simulation state into the hash: the time of every timer in index order, then which timers are paused.
     *
     * @param hash  the hash being computed
     * @param scope the scope of the pass, {@link StateScope#SHARED} for the shared state hash or {@link StateScope#MACHINE} for the full one
     */
    @Override
    public void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope) {
        hash.mixArray(this.remaining);
        hash.mixBooleans(this.paused, 0, this.paused.length);
    }

    /**
     * Tests whether this part can write its state concurrently with the other parts of its game that answer {@code true}
     * ({@link StateSnapshotBuffer#capture}). Such a part's {@link #writeSnapshot} only reads, or changes
     * only state that no other part's {@link #writeSnapshot}, {@link StateHashContributor#contributeStateHash} or getter reads, and writes the same
     * values on any thread. It never runs while the game runs a tick or while the same part writes its state for another capture. A part made of
     * other contributors answers for them too ({@link SnapshotContributor#isConcurrentCaptureReady}). A part that answers {@code false} is written
     * alone, after every part before it and before every part after it, as a single writer writes it.
     * <p>
     * Writing reads only this part's own state.
     *
     * @return {@code true}
     */
    @Override
    public boolean canCaptureConcurrently() {
        return true;
    }

    /**
     * Writes this part of the simulation state: the time of every timer in index order, then which timers are paused.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        writer.writeInts(this.remaining);
        writer.writeBooleans(this.paused);
    }

    /**
     * Reads this part of the simulation state back, replacing the current values.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early or holds another number of timers
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        reader.readInts(this.remaining);
        reader.readBooleans(this.paused);
    }

    private int checkTimer(int timer) {
        if (timer < 0 || timer >= this.remaining.length) {
            throw Exceptions.newIndexOutOfBoundsException("No timer {0}; the trigger system has {1}.", timer, this.remaining.length);
        }

        return timer;
    }
}
