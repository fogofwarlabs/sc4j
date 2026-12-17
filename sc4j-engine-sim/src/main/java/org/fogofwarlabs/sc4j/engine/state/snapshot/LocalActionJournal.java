package org.fogofwarlabs.sc4j.engine.state.snapshot;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Keeps the client's writes to the local state of one game between ticks ({@link LocalAction}) and applies them again after a restore undid
 * them. Every write to such local state goes through {@link #run}. Inside a run of a tick, a replay of pending actions or another action, an
 * action is applied only. Between ticks, it is applied and kept with the tick that runs next.
 * <p>
 * The position, the number of actions applied so far, is written to the local section of the game's state snapshots. After a restore, the kept
 * actions from the restored position on are pending and replayed in order before the run of their tick. A drop of the course
 * ({@link Simulation#dropCourse}) drops the pending actions; a confirmation
 * ({@link Simulation#confirm}) drops the applied actions of the confirmed ticks.
 * <p>
 * Determinism contract: an action writes only local state of this machine. The journal is not thread-safe.
 */
public final class LocalActionJournal implements LocalSnapshotContributor {
    /**
     * Holds one kept action with the tick before whose run it was made.
     */
    private static final class Entry {
        private final int tick;
        private final @NotNull LocalAction action;

        private Entry(int tick, @NotNull LocalAction action) {
            this.tick   = tick;
            this.action = action;
        }
    }

    private final @NotNull SnapshotSubject game;

    private final @NotNull List<@NotNull Entry> entries;
    private long firstIndex;
    private long position;

    private boolean running;
    private boolean replaying;
    private boolean applying;

    /**
     * Creates a {@link LocalActionJournal} instance without actions at position {@code 0}.
     *
     * @param game the game, whose tick the kept actions take
     */
    @ApiStatus.Internal
    public LocalActionJournal(@NotNull SnapshotSubject game) {
        this.game = game;

        this.entries    = new ArrayList<>();
        this.firstIndex = 0L;
        this.position   = 0L;

        this.running   = false;
        this.replaying = false;
        this.applying  = false;
    }

    /**
     * @return the number of actions applied so far, confirmed and dropped actions included
     */
    public long getPosition() {
        return this.position;
    }

    /**
     * @return the number of kept actions, applied and pending
     */
    public int getActionCount() {
        return this.entries.size();
    }

    /**
     * @return the number of kept actions from the position on, not applied yet
     */
    public int getPendingCount() {
        return this.entries.size() - this.toEntryIndex(this.position);
    }

    /**
     * @return {@code true} while the journal replays pending actions, {@code false} otherwise
     */
    public boolean isReplaying() {
        return this.replaying;
    }

    /**
     * @return {@code true} inside a run of a tick or a setup tick, {@code false} between ticks
     */
    public boolean isRunning() {
        return this.running;
    }

    /**
     * Sets whether a run of a tick or a setup tick is going on, in which every action is applied only.
     *
     * @param running {@code true} inside a run of a tick or a setup tick, {@code false} between ticks
     */
    @ApiStatus.Internal
    public void setRunning(boolean running) {
        this.running = running;
    }


    /**
     * Runs a write to the local state. Inside a run of a tick, a replay or another action, the action is applied only. Between ticks, the
     * pending actions up to the next tick are replayed first, then the action is applied and kept at the position with the next tick.
     *
     * @param action the action, with the values it writes
     */
    public void run(@NotNull LocalAction action) {
        if (this.running || this.replaying || this.applying) {
            action.apply();

            return;
        }

        int tick = this.game.getTick();

        this.replay(tick);

        this.applying = true;

        try {
            action.apply();
        } finally {
            this.applying = false;
        }

        this.entries.add(this.toEntryIndex(this.position), new Entry(tick, action));
        this.position++;
    }

    /**
     * Writes the local values of this part into the local section of a state snapshot: the position.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeLocalSnapshot(@NotNull StateSnapshotWriter writer) {
        writer.writeLong(this.position);
    }

    /**
     * Reads the local values of this part back from the local section of a state snapshot, replacing the current values.
     * <p>
     * Reads the position; the kept actions from there on are pending. A position outside the kept actions empties the journal at that position.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the local section ends early or the position is negative
     */
    @Override
    public void readLocalSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        long read = reader.readLong();

        if (read < 0L) {
            throw Exceptions.newIOException("The local section holds the action position {0}.", read);
        }

        if (read < this.firstIndex || read > this.firstIndex + this.entries.size()) {
            this.entries.clear();

            this.firstIndex = read;
        }

        this.position = read;
    }

    /**
     * Begins a run of a tick: replays the pending actions up to the tick, then applies every later action only until the run ends
     * ({@link #setRunning}).
     *
     * @param tick the tick that runs
     */
    @ApiStatus.Internal
    public void prepare(int tick) {
        this.replay(tick);

        this.running = true;
    }

    /**
     * Drops the pending actions.
     */
    @ApiStatus.Internal
    public void dropCourse() {
        int pendingIndex = this.toEntryIndex(this.position);

        this.entries.subList(pendingIndex, this.entries.size()).clear();
    }

    /**
     * Drops the applied actions of the confirmed ticks, the ticks below a count.
     *
     * @param ticks the number of ticks confirmed so far
     */
    @ApiStatus.Internal
    public void confirm(int ticks) {
        int appliedCount = this.toEntryIndex(this.position);
        int dropped = 0;

        while (dropped < appliedCount && this.entries.get(dropped).tick < ticks) {
            dropped++;
        }

        if (dropped == 0) {
            return;
        }

        this.entries.subList(0, dropped).clear();

        this.firstIndex += dropped;
    }

    /**
     * Applies the pending actions up to a tick in order, advancing the position before each one.
     */
    private void replay(int tick) {
        int index = this.toEntryIndex(this.position);

        if (index >= this.entries.size() || this.entries.get(index).tick > tick) {
            return;
        }

        this.replaying = true;

        try {
            while (index < this.entries.size() && this.entries.get(index).tick <= tick) {
                Entry entry = this.entries.get(index);

                this.position++;
                index++;
                entry.action.apply();
            }
        } finally {
            this.replaying = false;
        }
    }

    /**
     * Converts an absolute action index from {@link #firstIndex} on to the index of its kept entry.
     */
    private int toEntryIndex(long index) {
        return (int) (index - this.firstIndex);
    }
}
