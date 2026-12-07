package org.fogofwarlabs.sc4j.engine.state.snapshot;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Keeps the client's writes to the local state of one game between ticks ({@link LocalAction}), for a game whose tick code also writes that
 * state, so that a restore that undid them applies them again before the run of their tick. The owner of a piece of local state runs every
 * write through {@link #run}, from the client and from the tick code alike: inside a run of a tick (from
 * {@link org.fogofwarlabs.sc4j.engine.simulation.Simulation#prepareTick} to the end of the tick, setup ticks and tick listeners included) and
 * while the journal replays, the action is applied only; between ticks, the journal applies it and keeps it with the tick that runs next.
 * <p>
 * The position, the number of actions applied so far, is part of the local section of the game's state snapshots
 * ({@link SnapshotSubject#writeLocalSnapshot}). After a restore, the kept actions from the restored position on are pending: before each run
 * of a tick, after the per-tick machine inputs ({@link MachineInputRecord}), the simulation replays the pending actions of that tick and of
 * earlier ones, in order. A drop of the course drops the pending actions
 * ({@link org.fogofwarlabs.sc4j.engine.simulation.Simulation#dropCourse}), and a confirmed tick drops the applied actions of the ticks below it
 * ({@link org.fogofwarlabs.sc4j.engine.simulation.Simulation#confirm}). A driver that never restores confirms each tick after it ran, so the
 * journal keeps no action for long.
 * <p>
 * Determinism contract: an action writes only local state of this machine; nothing the state hash or the shared part of the snapshot covers
 * depends on it. The journal is not thread-safe; it runs on the game's thread.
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
     * Creates a {@link LocalActionJournal} instance without actions at position {@code 0}. Only the engine's game creates its journal.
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
     * @return the position: the number of actions applied so far, the actions confirmed away included
     */
    public long getPosition() {
        return this.position;
    }

    /**
     * @return the kept actions, applied and pending
     */
    public int getActionCount() {
        return this.entries.size();
    }

    /**
     * @return the kept actions from the position on, which the replay before the run of their tick applies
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
     * @return {@code true} inside a run of a tick, from {@link org.fogofwarlabs.sc4j.engine.simulation.Simulation#prepareTick} to the end of
     *         the tick, and inside a setup tick, {@code false} between ticks
     */
    public boolean isRunning() {
        return this.running;
    }


    /**
     * Runs a write to the local state. Inside a run of a tick, while the journal replays and inside an action that the journal applies, the
     * action is applied only. Between ticks, the journal first replays the pending actions of the tick that runs next and of earlier ones, then
     * applies the action and keeps it at the position, with the tick that runs next; the pending actions of later ticks follow it.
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
     * Writes the position into the local section of a state snapshot.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeLocalSnapshot(@NotNull StateSnapshotWriter writer) {
        writer.writeLong(this.position);
    }

    /**
     * Reads the position back from the local section of a state snapshot: the kept actions from there on are pending. A position outside the
     * kept actions, of a snapshot whose actions the journal no longer holds, empties the journal at that position.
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
     * Begins a run of a tick: replays the pending actions of the tick and of earlier ones, in order, then applies every later action only, until
     * the run ends ({@link #setRunning}). Only the game's simulation begins the runs.
     *
     * @param tick the tick that runs
     */
    @ApiStatus.Internal
    public void prepare(int tick) {
        this.replay(tick);

        this.running = true;
    }

    /**
     * Sets whether a run of a tick or a setup tick is going on, in which every action is applied only. Only the game's simulation sets it.
     *
     * @param running whether a run is going on
     */
    @ApiStatus.Internal
    public void setRunning(boolean running) {
        this.running = running;
    }

    /**
     * Drops the pending actions: the course after the game's tick, which they belong to, is dropped. Only the game's simulation drops the course.
     */
    @ApiStatus.Internal
    public void dropCourse() {
        int pendingIndex = this.toEntryIndex(this.position);

        this.entries.subList(pendingIndex, this.entries.size()).clear();
    }

    /**
     * Drops the applied actions of the ticks below a count, which no restore reaches any more. Only the game's simulation confirms the ticks.
     *
     * @param ticks the ticks confirmed so far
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
     * Applies the pending actions of a tick and of earlier ones in order, each counted applied before it runs.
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
