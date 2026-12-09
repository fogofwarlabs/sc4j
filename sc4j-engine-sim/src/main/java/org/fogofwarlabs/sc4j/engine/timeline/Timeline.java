package org.fogofwarlabs.sc4j.engine.timeline;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.log.LogLevel;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.TickEffects;
import org.fogofwarlabs.sc4j.engine.simulation.TickInputs;
import org.fogofwarlabs.sc4j.engine.simulation.TickListener;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotPartListener;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayDeque;

/**
 * Runs one game along a timeline of ticks that it can rewind and run again, without any network: the core of a rollback session, a replay
 * seek and anything else that rewinds a game. The timeline runs the ticks of its game through the game's {@link Simulation}, which it creates
 * or takes before its first regular tick (after the game's setup ticks), with each tick's {@link TickInputs}, and keeps the inputs
 * of every tick it can still reach. Before a run of a tick whose inputs are not confirmed yet it captures the game's state into a reused
 * {@link StateSnapshotBuffer}: every {@link #getSnapshotInterval()}-th tick, and any tick with no snapshot within one interval before it, so
 * that a restore for a tick that ran with inputs not confirmed yet runs at most the interval less one tick before it. A snapshot is captured
 * between ticks, before the tick's commands. Unless the owner asks for checked restores ({@link #setRestoreChecked}), a capture and a restore
 * compute no state hash; with them, a capture keeps the state hash of the tick, and a restore checks that the restored game reaches it and that
 * the game's systems keep it when they bring their local state in line ({@link Simulation#restore(StateSnapshotBuffer, boolean)}).
 * <ul>
 *     <li>{@link #advance} runs the next new tick with its inputs;</li>
 *     <li>{@link #setInputs} replaces the inputs of a tick; a tick that ran is dirty from then on;</li>
 *     <li>{@link #resimulate} restores the nearest snapshot at or before the first dirty tick and runs the ticks up to the present again, at
 *     most a budget of ticks per call;</li>
 *     <li>{@link #rewind} restores the nearest snapshot at or before a tick and runs the ticks up to it;</li>
 *     <li>{@link #confirm} makes the inputs of the ticks below a count final: the timeline releases the snapshots no rewind needs any more and
 *     confirms the ticks that ran with final inputs in the simulation;</li>
 *     <li>{@link #truncate} drops the ticks after the game's tick, so that a rewound game goes on along a new course, and drops that course
 *     in the simulation ({@link Simulation#dropCourse}).</li>
 * </ul>
 * The timeline runs every tick unrecorded ({@link Simulation#tickUnrecorded}): its owner records each tick once its inputs are final
 * ({@link Simulation#recordTick}). The simulation's {@link TickListener}s hear every run and restore, and its {@link TickEffects} journal
 * keeps the effects of the ticks that may run again; the timeline measures its captures, restores and simulation, the bytes of the snapshots
 * it keeps and the capture of each part of the game's state in its {@link TimelineCosts}. A capture copies the parts whose revision did not
 * change from the newest kept snapshot ({@link SnapshotContributor#getSnapshotRevision()}). A re-simulation or a rewind hands the game back to
 * the client with the live machine inputs a restore kept ({@link Simulation#applyLiveInputs}). An owner that never confirms (a
 * {@link org.fogofwarlabs.sc4j.engine.session.ReplayPlayer}) keeps the inputs of every tick and the snapshot of its first tick, so its timeline
 * rewinds to any tick it ran; such an owner confirms the effects of the ticks it reached in the simulation itself
 * ({@link Simulation#confirmEffects}).
 * <p>
 * The owner may bound the bytes of the snapshots the timeline keeps ({@link #setSnapshotByteLimit}); without a limit the timeline keeps every
 * snapshot until confirmed ticks release it. Past the limit the timeline thins its snapshots: it releases, one at a time, the snapshot between its
 * oldest and its newest one whose neighbours lie closest together for its distance from the newest snapshot, so that the kept snapshots lie further
 * apart the older they are. The oldest snapshot, the start of a timeline that never confirms, and the newest one stay, so the timeline keeps more
 * than the limit when those two alone exceed it. A rewind to a tick whose near snapshots were thinned restores the nearest earlier kept snapshot and
 * runs the ticks from there; a confirm keeps the newest snapshot at or before the first tick whose inputs may still change if that tick ran.
 * <p>
 * A released snapshot leaves its buffer to the timeline's spare buffers, from which the next captures take theirs before they create one. A
 * restore or a {@link #truncate} keeps the buffers of the snapshots it releases, which the runs of the ticks after it capture again; a confirm
 * or a thinning that releases snapshots drops the spare buffers beyond the snapshots of the rewind depth ({@link #setRewindDepth}) less the
 * kept snapshots, plus {@value #SPARE_BUFFERS}. An owner that runs at most that depth past the confirmed ticks so holds no more buffers than
 * the snapshots of the depth plus {@value #SPARE_BUFFERS}, and captures without creating a buffer once it holds them. The timeline's costs count
 * the buffers and the bytes of their arrays ({@link TimelineCosts#getBufferCount()}, {@link TimelineCosts#getBufferBytes()}).
 * <p>
 * A timeline of a game that cannot snapshot ({@link Game#canSnapshot()}) captures nothing while the inputs of every tick are final before it
 * runs, such as those of a session that only delays its inputs; a capture, for a tick whose inputs are not final, fails with an
 * {@link IllegalStateException} that names the system that keeps the game from a snapshot.
 * <p>
 * A tick that fails ({@link Simulation#isFailed()}) stops the timeline at that tick. A rewind to that tick or an earlier one, or a
 * re-simulation from an earlier dirty tick, restores a snapshot at or before the failed tick and so ends the failure: the timeline runs its
 * ticks again from there, and the same inputs fail the same tick again.
 * <p>
 * Determinism contract: the game state is complete in the game's snapshot, the inputs of a tick depend only on the tick and the game, and a
 * tick listener writes nothing the snapshot or the state hash covers. The timeline is not thread-safe; it runs on the game's thread.
 */
public final class Timeline {
    /**
     * The ticks between two snapshots of a timeline created without its own interval: a snapshot before every tick.
     */
    public static final int DEFAULT_SNAPSHOT_INTERVAL = 1;
    /**
     * The snapshot tick {@link #findSnapshotTick} gives when the timeline holds no snapshot at or before a tick.
     */
    public static final int NO_SNAPSHOT_TICK = -1;
    /**
     * The snapshot byte limit of a timeline whose owner sets none: the timeline thins no snapshot.
     */
    public static final long NO_SNAPSHOT_BYTE_LIMIT = Long.MAX_VALUE;
    /**
     * The rewind depth of a timeline whose owner sets none: the snapshots of the depth are only the one at or before the first tick whose inputs
     * may still change.
     */
    public static final int NO_REWIND_DEPTH = 0;
    /**
     * The spare buffers a timeline keeps beyond the snapshots of its rewind depth: the buffer of the next capture.
     */
    public static final int SPARE_BUFFERS = 1;

    /**
     * The value of a tick that names none, above every tick.
     */
    private static final int NO_TICK = Integer.MAX_VALUE;
    /**
     * The value of a snapshot tick when the timeline holds no snapshot, below every tick.
     */
    private static final int NO_SNAPSHOT = Integer.MIN_VALUE;
    /**
     * The first capacity of the rings of inputs and snapshots, a power of two.
     */
    private static final int INITIAL_CAPACITY = 16;
    /**
     * The captures between two DEBUG reports of the costs of the parts.
     */
    private static final int PART_COST_LOG_CAPTURES = 1024;

    private static final @NotNull Logger LOGGER = Logger.of(Timeline.class);

    /**
     * Hands over the commands of the running tick: the inputs of the timeline's simulation.
     */
    private final class RunningInputs implements TickInputs {
        /**
         * Hands over the commands of a tick at its command point, in their order: those of the running tick's inputs.
         *
         * @param game the game in its state before the tick's commands
         * @param tick the tick
         * @param sink the sink of the commands, which executes them
         * @throws IllegalStateException if the game runs a tick outside the timeline
         */
        @Override
        public void submitInputs(@NotNull Game game, int tick, @NotNull CommandSink sink) {
            TickInputs inputs = Timeline.this.running;

            if (inputs == null) {
                throw Exceptions.newIllegalStateException("The game runs a tick outside its timeline.");
            }

            inputs.submitInputs(game, tick, sink);
        }
    }

    /**
     * Measures the capture of each part of the game's shared state into the timeline's costs.
     */
    private final class PartTimer implements SnapshotPartListener {
        private long partStart;

        private PartTimer() {
            this.partStart = 0L;
        }

        /**
         * Called before a part writes its values or is copied from the reference capture: notes the start time.
         *
         * @param index the index of the part in the capture's part order
         * @param part  the part
         */
        @Override
        public void onPartStarted(int index, @NotNull SnapshotContributor part) {
            this.partStart = System.nanoTime();
        }

        /**
         * Called once a part is in the capture: adds its bytes and the time since its start to the timeline's costs.
         *
         * @param index  the index of the part in the capture's part order
         * @param part   the part
         * @param bytes  the bytes the part took in the capture
         * @param copied {@code true} if the part was copied from the reference capture as its revision did not change, {@code false} if it wrote its values
         */
        @Override
        public void onPartWritten(int index, @NotNull SnapshotContributor part, int bytes, boolean copied) {
            Timeline.this.costs.addPart(index, part, bytes, System.nanoTime() - this.partStart, copied);
        }
    }

    private int snapshotInterval;
    private long snapshotByteLimit;
    private int rewindDepth;
    private boolean restoreChecked;

    private final @NotNull Simulation simulation;
    private final @NotNull TimelineCosts costs;
    private final @NotNull PartTimer partTimer;

    private @Nullable TickInputs @NotNull [] inputs;

    private @Nullable StateSnapshotBuffer @NotNull [] snapshots;
    private int @NotNull [] snapshotTicks;
    private int snapshotStart;
    private int snapshotCount;
    private final @NotNull ArrayDeque<@NotNull StateSnapshotBuffer> spareBuffers;

    private int tick;
    private int present;
    private int confirmed;
    private int dirty;

    private @Nullable TickInputs running;

    private int restoreCount;
    private int resimulatedTicks;

    /**
     * Creates a {@link Timeline} instance of a game between ticks, with a snapshot before every tick that is not confirmed yet. The timeline
     * starts at the game's tick: the ticks before it are confirmed.
     *
     * @param game the game, whose simulation the timeline creates
     */
    public Timeline(@NotNull Game game) {
        this(game, DEFAULT_SNAPSHOT_INTERVAL);
    }

    /**
     * Creates a {@link Timeline} instance of a game between ticks. The timeline starts at the game's tick: the ticks before it are confirmed.
     *
     * @param game             the game, whose simulation the timeline creates
     * @param snapshotInterval the ticks between two snapshots, at least {@code 1}: a rewind runs at most that many ticks, more after thinning
     * @throws IllegalArgumentException if the interval is below {@code 1}
     */
    public Timeline(@NotNull Game game, int snapshotInterval) {
        this(new Simulation(game), snapshotInterval);
    }

    /**
     * Creates a {@link Timeline} instance over a simulation created without inputs, before its first regular tick (after the game's setup
     * ticks): the timeline binds the simulation's inputs. The timeline starts at the game's tick: the ticks before it are confirmed.
     *
     * @param simulation       the simulation of the game, created without inputs
     * @param snapshotInterval the ticks between two snapshots, at least {@code 1}: a rewind runs at most that many ticks, more after thinning
     * @throws IllegalArgumentException if the interval is below {@code 1}
     * @throws IllegalStateException    if the simulation is bound to its inputs already or ran a regular tick
     */
    public Timeline(@NotNull Simulation simulation, int snapshotInterval) {
        if (snapshotInterval < 1) {
            throw Exceptions.newIllegalArgumentException("Invalid snapshot interval: {0}", snapshotInterval);
        }

        Game game = simulation.getGame();

        simulation.setInputs(new RunningInputs());

        this.snapshotInterval  = snapshotInterval;
        this.snapshotByteLimit = NO_SNAPSHOT_BYTE_LIMIT;
        this.rewindDepth       = NO_REWIND_DEPTH;
        this.restoreChecked    = false;

        this.simulation = simulation;
        this.costs      = new TimelineCosts(this);
        this.partTimer  = new PartTimer();

        this.inputs = new TickInputs[INITIAL_CAPACITY];

        this.snapshots     = new StateSnapshotBuffer[INITIAL_CAPACITY];
        this.snapshotTicks = new int[INITIAL_CAPACITY];
        this.snapshotStart = 0;
        this.snapshotCount = 0;
        this.spareBuffers  = new ArrayDeque<>();

        this.tick      = game.getClock().getTick();
        this.present   = this.tick;
        this.confirmed = this.tick;
        this.dirty     = NO_TICK;

        this.running = null;

        this.restoreCount     = 0;
        this.resimulatedTicks = 0;
    }

    /**
     * @return the ticks between two snapshots
     */
    public int getSnapshotInterval() {
        return this.snapshotInterval;
    }

    /**
     * Sets the ticks between two snapshots from the next capture on; the measured costs name it ({@link TimelineCosts#getSnapshotInterval()}).
     * The snapshots the timeline holds stay: until the confirmed ticks release them, a rewind between snapshots captured before the change runs
     * up to the earlier interval less one tick.
     *
     * @param snapshotInterval the ticks between two snapshots, at least {@code 1}
     * @throws IllegalArgumentException if the interval is below {@code 1}
     */
    public void setSnapshotInterval(int snapshotInterval) {
        if (snapshotInterval < 1) {
            throw Exceptions.newIllegalArgumentException("Invalid snapshot interval: {0}", snapshotInterval);
        }

        this.snapshotInterval = snapshotInterval;
    }

    /**
     * @return the most bytes the kept snapshots hold before the timeline thins them, {@link #NO_SNAPSHOT_BYTE_LIMIT} unless set
     */
    public long getSnapshotByteLimit() {
        return this.snapshotByteLimit;
    }

    /**
     * Sets the most bytes of captured values the kept snapshots hold ({@link TimelineCosts#getSnapshotBytes()}): past it, the timeline thins
     * its snapshots, at once and after every capture, as the class description says.
     *
     * @param bytes the limit in bytes, {@code 0} or more, or {@link #NO_SNAPSHOT_BYTE_LIMIT} for none
     * @throws IllegalArgumentException if the limit is negative
     */
    public void setSnapshotByteLimit(long bytes) {
        if (bytes < 0) {
            throw Exceptions.newIllegalArgumentException("Invalid snapshot byte limit: {0}", bytes);
        }

        this.snapshotByteLimit = bytes;

        this.thinSnapshots();
    }

    /**
     * @return the most ticks the owner runs past the confirmed ticks, which a re-simulation or a rewind reaches back over, {@link #NO_REWIND_DEPTH} unless set
     */
    public int getRewindDepth() {
        return this.rewindDepth;
    }

    /**
     * Sets the most ticks the owner runs past the confirmed ticks, which a re-simulation or a rewind reaches back over: from then on the timeline
     * keeps spare buffers for the snapshots of that depth, one at or before the first tick whose inputs may still change and one per snapshot
     * interval in the depth, less the kept snapshots, plus {@value #SPARE_BUFFERS}, and drops the spare buffers beyond them at once.
     *
     * @param ticks the depth in ticks, {@code 0} or more
     * @throws IllegalArgumentException if the depth is negative
     */
    public void setRewindDepth(int ticks) {
        if (ticks < 0) {
            throw Exceptions.newIllegalArgumentException("Invalid rewind depth: {0}", ticks);
        }

        this.rewindDepth = ticks;

        this.dropSpareBuffers();
    }

    /**
     * @return {@code true} if the captures keep the state hash of their tick and the restores of those snapshots check it, {@code false} (the
     *         default) if they compute no state hash
     */
    public boolean isRestoreChecked() {
        return this.restoreChecked;
    }

    /**
     * Sets whether the restores check the restored state against the state hash of the snapshot's tick, from the next capture on: such a capture
     * keeps the state hash, and a restore of a snapshot that holds it checks that the restored game reaches it and that the game's systems keep it
     * when they bring their local state in line ({@link Simulation#restore(StateSnapshotBuffer, boolean)}). A snapshot captured without the state
     * hash restores without check. The check costs a state hash at every capture and at least one at every restore, and changes no tick the
     * timeline runs.
     *
     * @param restoreChecked {@code true} to check the restores, {@code false} to compute no state hash for them
     */
    public void setRestoreChecked(boolean restoreChecked) {
        this.restoreChecked = restoreChecked;
    }

    /**
     * @return the simulation of the game, which the timeline creates and runs; its listeners hear every run and restore
     */
    public @NotNull Simulation getSimulation() {
        return this.simulation;
    }

    /**
     * @return the measured costs of the timeline's captures, restores and simulation
     */
    public @NotNull TimelineCosts getCosts() {
        return this.costs;
    }

    /**
     * @return the tick of the game in the current timeline, the tick that runs next
     */
    public int getTick() {
        return this.tick;
    }

    /**
     * @return the ticks of the timeline: the present that a re-simulation reaches, {@link #getTick()} or later after a restore
     */
    public int getPresentTick() {
        return this.present;
    }

    /**
     * @return the ticks whose inputs are final
     */
    public int getConfirmedTick() {
        return this.confirmed;
    }

    /**
     * @return the oldest tick a rewind reaches: the tick of the oldest snapshot the timeline holds, or {@link #getTick()} without one
     */
    public int getOldestTick() {
        return this.snapshotCount > 0 ? this.getSnapshotTick(0) : this.tick;
    }

    /**
     * @return {@code true} if a tick that ran got other inputs since, so that the ticks from there run again, {@code false} otherwise
     */
    public boolean isDirty() {
        return this.dirty != NO_TICK;
    }

    /**
     * @return the snapshots the timeline holds
     */
    public int getSnapshotCount() {
        return this.snapshotCount;
    }

    /**
     * @return the restores of the game to an earlier tick so far, by a re-simulation or a rewind
     */
    public int getRestoreCount() {
        return this.restoreCount;
    }

    /**
     * @return the ticks run again after restores so far
     */
    public int getResimulatedTicks() {
        return this.resimulatedTicks;
    }


    /**
     * Tests whether the timeline holds a snapshot of the game before a tick.
     *
     * @param tick the tick
     * @return {@code true} if the timeline holds a snapshot of the tick, {@code false} otherwise
     */
    public boolean hasSnapshot(int tick) {
        int index = this.findSnapshot(tick);

        return index >= 0 && this.getSnapshotTick(index) == tick;
    }

    /**
     * Finds the nearest snapshot at or before a tick: a {@link #rewind} to the snapshot's tick restores it and runs no tick, unless an earlier
     * tick is dirty.
     *
     * @param tick the tick
     * @return the tick of the newest snapshot the timeline holds at or before the tick, or {@link #NO_SNAPSHOT_TICK} if it holds none there
     */
    public int findSnapshotTick(int tick) {
        int index = this.findSnapshot(tick);

        return index >= 0 ? this.getSnapshotTick(index) : NO_SNAPSHOT_TICK;
    }

    /**
     * Tests whether the timeline holds a snapshot of a tick with the tick's state hash: a snapshot captured while the restores are checked
     * ({@link #isRestoreChecked()}).
     *
     * @param tick the tick
     * @return {@code true} if the timeline holds a snapshot of the tick with its state hash, {@code false} otherwise
     */
    public boolean hasSnapshotHash(int tick) {
        StateSnapshotBuffer snapshot = this.findTickSnapshot(tick);

        return snapshot != null && snapshot.isHashed();
    }

    /**
     * Returns the state hash of the snapshot of a tick: the game's state hash at the tick's command point.
     *
     * @param tick the tick
     * @return the state hash
     * @throws IllegalStateException if the timeline holds no snapshot of the tick with its state hash ({@link #hasSnapshotHash})
     */
    public long getSnapshotHash(int tick) {
        StateSnapshotBuffer snapshot = this.findTickSnapshot(tick);

        if (snapshot == null || !snapshot.isHashed()) {
            throw Exceptions.newIllegalStateException("The timeline holds no snapshot of tick {0} with its state hash.", tick);
        }

        return snapshot.getStateHash();
    }


    /**
     * Runs the next new tick at the present with its inputs: the timeline keeps them for the runs again of the tick.
     *
     * @param inputs the inputs of the tick
     * @throws IllegalStateException if the game is not at the present or a tick is dirty
     */
    public void advance(@NotNull TickInputs inputs) {
        if (this.tick != this.present || this.dirty != NO_TICK) {
            throw Exceptions.newIllegalStateException("The timeline runs a new tick only at its present {0} without dirty tick, not at {1}.",
                                                      this.present, this.tick);
        }

        this.ensureInputCapacity(this.present + 1 - this.getOldestTick());
        this.inputs[this.present & (this.inputs.length - 1)] = inputs;

        this.runTick();
    }

    /**
     * Replaces the inputs of a tick of the timeline. A tick that ran is dirty from then on: the next {@link #resimulate} restores the game to
     * it and runs it again, also when the same inputs object holds other commands now.
     *
     * @param tick   the tick, from {@link #getConfirmedTick()} and {@link #getOldestTick()} up to before {@link #getPresentTick()}
     * @param inputs the inputs of the tick
     * @throws IllegalArgumentException if the tick is confirmed or outside the timeline
     */
    public void setInputs(int tick, @NotNull TickInputs inputs) {
        if (tick < this.confirmed || tick < this.getOldestTick() || tick >= this.present) {
            throw Exceptions.newIllegalArgumentException("The timeline reaches ticks {0} to {1} confirmed below {2}, not tick {3}.",
                                                         this.getOldestTick(), this.present - 1, this.confirmed, tick);
        }

        this.inputs[tick & (this.inputs.length - 1)] = inputs;

        if (tick < this.tick) {
            this.dirty = Math.min(this.dirty, tick);
        }
    }

    /**
     * Brings the game up to the present: restores the nearest snapshot at or before the first dirty tick, if a tick is dirty, and runs the ticks
     * up to the present again, at most a budget of ticks; a longer re-simulation continues at the next call. Each call hands the game back to the
     * client with the live machine inputs a restore kept ({@link Simulation#applyLiveInputs}).
     *
     * @param budget the most ticks this call runs, at least {@code 1}
     * @return {@code true} if the game reached the present, {@code false} if the re-simulation continues at the next call
     * @throws IllegalArgumentException if the budget is below {@code 1}
     * @throws IllegalStateException    if the timeline holds no snapshot at or before the dirty tick, or a checked restore's local state rebuild changed the state hash
     * @throws UncheckedIOException     if a snapshot does not restore or a checked restore does not reach the snapshot's state hash
     */
    public boolean resimulate(int budget) {
        if (budget < 1) {
            throw Exceptions.newIllegalArgumentException("Invalid re-simulation budget: {0}", budget);
        }

        if (this.dirty != NO_TICK) {
            this.restore(this.dirty);
        }

        int remaining = budget;

        while (this.tick < this.present) {
            if (remaining == 0) {
                this.simulation.applyLiveInputs();

                return false;
            }

            this.runTick();
            this.resimulatedTicks++;
            remaining--;
        }

        this.simulation.applyLiveInputs();

        return true;
    }

    /**
     * Brings the game to a tick of the timeline: restores the nearest snapshot at or before the tick, or at or before the first dirty tick
     * if that is earlier, when the game is past it or failed at it ({@link Simulation#isFailed()}), and runs the ticks up to it. The ticks
     * after it stay in the timeline; {@link #resimulate} runs them again. The rewind hands the game back to the client with the live machine
     * inputs a restore kept ({@link Simulation#applyLiveInputs}).
     *
     * @param tick the tick, from {@link #getOldestTick()} up to {@link #getPresentTick()}
     * @throws IllegalArgumentException if the tick is outside the timeline
     * @throws IllegalStateException    if the timeline holds no snapshot at or before the restored tick, or a checked restore's local state rebuild changed the state hash
     * @throws UncheckedIOException     if a snapshot does not restore or a checked restore does not reach the snapshot's state hash
     */
    public void rewind(int tick) {
        if (tick < this.getOldestTick() || tick > this.present) {
            throw Exceptions.newIllegalArgumentException("The timeline reaches ticks {0} to {1}, not tick {2}.",
                                                         this.getOldestTick(), this.present, tick);
        }

        int target = Math.min(tick, this.dirty);

        if (target < this.tick || target == this.tick && this.simulation.isFailed()) {
            this.restore(target);
        }

        while (this.tick < tick) {
            this.runTick();
            this.resimulatedTicks++;
        }

        this.simulation.applyLiveInputs();
    }

    /**
     * Makes the inputs of the ticks below a count final: no {@link #setInputs} reaches them any more, and the ticks from there on are
     * captured before they run. The timeline releases the snapshots that no rewind needs any more and confirms the ticks that ran with final
     * inputs in the simulation ({@link Simulation#confirm}).
     *
     * @param ticks the ticks whose inputs are final, a count lower than the current one changes nothing
     */
    public void confirm(int ticks) {
        if (ticks <= this.confirmed) {
            return;
        }

        this.confirmed = ticks;

        this.releaseSnapshots();
        this.simulation.confirm(Math.min(this.confirmed, this.getOldestTick()));
    }

    /**
     * Drops the ticks after the game's tick: the present becomes the game's tick, the snapshots after it are released, the simulation drops the
     * course from there ({@link Simulation#dropCourse}), and the next {@link #advance} runs a new tick there with new inputs. An owner calls it
     * when a rewound game goes on along a new course, for example a replay player that runs a paused tick after a seek back.
     *
     * @throws IllegalStateException if a tick is dirty or the game's tick lies before the confirmed ticks
     */
    public void truncate() {
        if (this.dirty != NO_TICK || this.tick < this.confirmed) {
            throw Exceptions.newIllegalStateException("The timeline drops no tick before its confirmed tick {0} or with a dirty tick, at tick {1}.",
                                                      this.confirmed, this.tick);
        }

        this.releaseSnapshotsFrom(this.findSnapshot(this.tick) + 1);

        for (int dropped = this.tick; dropped < this.present; dropped++) {
            this.inputs[dropped & (this.inputs.length - 1)] = null;
        }

        this.present = this.tick;

        this.simulation.dropCourse();
    }

    /**
     * Runs the tick {@link #tick}: prepares the tick's local state in the simulation ({@link Simulation#prepareTick}), lets its inputs prepare,
     * captures its snapshot if its inputs are not final and the snapshot interval asks for one, and runs the tick unrecorded through the
     * simulation; the timeline's tick then follows the game's clock.
     */
    private void runTick() {
        Game game = this.simulation.getGame();
        int tick = this.tick;
        TickInputs tickInputs = this.inputs[tick & (this.inputs.length - 1)];

        if (game.getClock().getTick() != tick) {
            throw Exceptions.newIllegalStateException("The game is at tick {0}, outside its timeline at tick {1}.", game.getClock().getTick(), tick);
        }

        if (tickInputs == null) {
            throw Exceptions.newIllegalStateException("The timeline holds no inputs of tick {0}.", tick);
        }

        this.simulation.prepareTick();
        tickInputs.prepare(game, tick);

        if (tick >= this.confirmed && this.isCaptureTick(tick)) {
            this.capture(game, tick);
        }

        long start = System.nanoTime();

        this.running = tickInputs;

        try {
            this.simulation.tickUnrecorded();
        } finally {
            this.running = null;
        }

        this.costs.addSimulation(System.nanoTime() - start);

        this.tick    = game.getClock().getTick();
        this.present = Math.max(this.present, this.tick);

        this.releaseSnapshots();
        this.simulation.confirm(Math.min(this.confirmed, this.getOldestTick()));
    }

    /**
     * Restores the nearest snapshot at or before a tick through the simulation, checked if the snapshot holds its state hash, and drops the later
     * ones; the ticks from there up to the present run again.
     */
    private void restore(int target) {
        int index = this.findSnapshot(target);

        if (index < 0) {
            throw Exceptions.newIllegalStateException("The timeline holds no snapshot at or before tick {0}.", target);
        }

        int tick = this.getSnapshotTick(index);
        StateSnapshotBuffer snapshot = this.requireSnapshot(index);
        long start = System.nanoTime();

        try {
            this.simulation.restore(snapshot, snapshot.isHashed());
        } catch (IOException exception) {
            throw Exceptions.newUncheckedIOException(exception);
        }

        this.costs.addRestore(System.nanoTime() - start);
        this.restoreCount++;
        LOGGER.debug("TIMELINE: back to tick {0}, {1} ticks run again.", tick, this.present - tick);

        this.releaseSnapshotsFrom(index + 1);

        this.tick  = this.simulation.getTick();
        this.dirty = NO_TICK;
    }

    /**
     * Tests whether a run of a tick captures its snapshot: unless the timeline holds one of the tick, at every snapshot interval and when no
     * snapshot lies within one interval before the tick.
     */
    private boolean isCaptureTick(int tick) {
        int newest = this.snapshotCount > 0 ? this.getSnapshotTick(this.snapshotCount - 1) : NO_SNAPSHOT;

        if (newest == tick) {
            return false;
        }

        return tick % this.snapshotInterval == 0 || newest <= tick - this.snapshotInterval;
    }

    /**
     * Captures the game before a tick into the next slot of the snapshot ring, between ticks, with the state hash of the tick only while the
     * restores are checked: the slot takes a spare buffer, or a new one if there is none; the parts whose revision did not change since the newest
     * kept snapshot are copied from it, and the capture of each part is measured. Every {@value #PART_COST_LOG_CAPTURES} captures the costs of
     * the parts are logged at DEBUG. Then thins the snapshots if their bytes exceed the limit.
     */
    private void capture(@NotNull Game game, int tick) {
        if (this.snapshotCount == this.snapshots.length) {
            this.growSnapshots();
        }

        int slot = this.toSnapshotSlot(this.snapshotCount);
        StateSnapshotBuffer snapshot = this.snapshots[slot];

        if (snapshot == null) {
            snapshot = this.spareBuffers.pollFirst();
        }

        if (snapshot == null) {
            snapshot = new StateSnapshotBuffer();

            this.costs.addBuffer(snapshot.getCapacity());
        }

        this.snapshots[slot] = snapshot;

        int capacity = snapshot.getCapacity();
        StateSnapshotBuffer reference = this.snapshotCount > 0 ? this.requireSnapshot(this.snapshotCount - 1) : null;
        long start = System.nanoTime();

        snapshot.capture(game, this.restoreChecked, reference, this.partTimer);
        this.costs.addCapture(System.nanoTime() - start, snapshot.getSize());
        this.costs.addBufferBytes(snapshot.getCapacity() - capacity);

        this.snapshotTicks[slot] = tick;
        this.snapshotCount++;
        this.costs.addSnapshotBytes(snapshot.getSize());

        if (this.costs.getCaptureCount() % PART_COST_LOG_CAPTURES == 0 && LOGGER.isEnabled(LogLevel.DEBUG)) {
            LOGGER.debug("TIMELINE: part costs after {0} captures: {1}", this.costs.getCaptureCount(), this.costs.getPartCosts());
        }

        this.thinSnapshots();
    }

    /**
     * Thins the snapshots while their bytes exceed the limit: releases, one at a time, the snapshot between the oldest and the newest one with
     * the smallest ratio of the ticks between its two neighbours to the ticks from it to the newest snapshot, the oldest of them on a tie. After a
     * release, drops the spare buffers beyond those the timeline keeps.
     */
    private void thinSnapshots() {
        boolean released = false;

        while (this.snapshotCount > 2 && this.costs.getSnapshotBytes() > this.snapshotByteLimit) {
            int newestTick = this.getSnapshotTick(this.snapshotCount - 1);
            int thinned = 1;
            long thinnedGap = this.getSnapshotTick(2) - this.getSnapshotTick(0);
            long thinnedAge = newestTick - this.getSnapshotTick(1);

            for (int index = 2; index < this.snapshotCount - 1; index++) {
                long gap = this.getSnapshotTick(index + 1) - this.getSnapshotTick(index - 1);
                long age = newestTick - this.getSnapshotTick(index);

                if (gap * thinnedAge < thinnedGap * age) {
                    thinned    = index;
                    thinnedGap = gap;
                    thinnedAge = age;
                }
            }

            this.releaseSnapshot(thinned);

            released = true;
        }

        if (released) {
            this.dropSpareBuffers();
        }
    }

    /**
     * Releases a snapshot between the oldest and the newest one: its buffer goes to the spare buffers, and the later snapshots move up in the
     * ring order.
     */
    private void releaseSnapshot(int index) {
        this.releaseBuffer(index);

        for (int moved = index + 1; moved < this.snapshotCount; moved++) {
            int from = this.toSnapshotSlot(moved);
            int to = this.toSnapshotSlot(moved - 1);

            this.snapshots[to]     = this.snapshots[from];
            this.snapshotTicks[to] = this.snapshotTicks[from];
        }

        this.snapshots[this.toSnapshotSlot(this.snapshotCount - 1)] = null;
        this.snapshotCount--;
    }

    /**
     * Releases the snapshots from an index in the ring order on, the newest ones; their buffers go to the spare buffers for the captures of the
     * ticks that run again.
     */
    private void releaseSnapshotsFrom(int index) {
        for (int released = index; released < this.snapshotCount; released++) {
            this.releaseBuffer(released);
        }

        this.snapshotCount = index;
    }

    /**
     * Releases the snapshots that no rewind needs: those before the newest snapshot at or before the first tick whose commands may still
     * change, and that one too when it lies one snapshot interval or more before that tick and no tick from that tick on ran. Their buffers go
     * to the spare buffers; after a release, drops the spare buffers beyond those the timeline keeps.
     */
    private void releaseSnapshots() {
        int reach = Math.min(this.confirmed, this.dirty);
        boolean released = false;

        while (this.snapshotCount > 0) {
            int oldest = this.getSnapshotTick(0);

            if (oldest > reach) {
                break;
            }

            boolean newer = this.snapshotCount > 1 && this.getSnapshotTick(1) <= reach;

            if (!newer && (oldest > reach - this.snapshotInterval || reach < this.present)) {
                break;
            }

            this.releaseBuffer(0);

            this.snapshotStart = this.toSnapshotSlot(1);
            this.snapshotCount--;

            released = true;
        }

        if (released) {
            this.dropSpareBuffers();
        }
    }

    /**
     * Moves the buffer of a kept snapshot, by its index in the ring order, out of the ring to the front of the spare buffers, without its bytes in
     * the kept ones.
     */
    private void releaseBuffer(int index) {
        int slot = this.toSnapshotSlot(index);
        StateSnapshotBuffer buffer = this.requireSnapshot(index);

        this.costs.removeSnapshotBytes(buffer.getSize());

        this.snapshots[slot] = null;
        this.spareBuffers.addFirst(buffer);
    }

    /**
     * Drops the spare buffers, the ones released longest ago first, beyond those the timeline keeps: the snapshots of the rewind depth less the
     * kept snapshots, plus {@value #SPARE_BUFFERS}.
     */
    private void dropSpareBuffers() {
        int depthSnapshots = (this.rewindDepth + this.snapshotInterval - 1) / this.snapshotInterval + 1;
        int spares = Math.max(depthSnapshots - this.snapshotCount, 0) + SPARE_BUFFERS;

        while (this.spareBuffers.size() > spares) {
            this.costs.removeBuffer(this.spareBuffers.removeLast().getCapacity());
        }
    }

    /**
     * Returns the index in the ring order of the newest snapshot at or before a tick, or {@code -1} if there is none.
     */
    private int findSnapshot(int tick) {
        for (int index = this.snapshotCount - 1; index >= 0; index--) {
            if (this.getSnapshotTick(index) <= tick) {
                return index;
            }
        }

        return -1;
    }

    /**
     * Returns the snapshot of a tick, or {@code null} if the timeline holds none of the tick.
     */
    private @Nullable StateSnapshotBuffer findTickSnapshot(int tick) {
        int index = this.findSnapshot(tick);

        return index >= 0 && this.getSnapshotTick(index) == tick ? this.requireSnapshot(index) : null;
    }

    private int getSnapshotTick(int index) {
        return this.snapshotTicks[this.toSnapshotSlot(index)];
    }

    private @NotNull StateSnapshotBuffer requireSnapshot(int index) {
        StateSnapshotBuffer snapshot = this.snapshots[this.toSnapshotSlot(index)];

        if (snapshot == null) {
            throw Exceptions.newIllegalStateException("The timeline lost the buffer of snapshot {0}.", index);
        }

        return snapshot;
    }

    private int toSnapshotSlot(int index) {
        return (this.snapshotStart + index) & (this.snapshots.length - 1);
    }

    /**
     * Doubles the snapshot ring, keeping the order of its snapshots.
     */
    private void growSnapshots() {
        int capacity = this.snapshots.length;
        StateSnapshotBuffer[] grownSnapshots = new StateSnapshotBuffer[capacity * 2];
        int[] grownTicks = new int[capacity * 2];

        for (int index = 0; index < capacity; index++) {
            grownSnapshots[index] = this.snapshots[this.toSnapshotSlot(index)];
            grownTicks[index]     = this.snapshotTicks[this.toSnapshotSlot(index)];
        }

        this.snapshots     = grownSnapshots;
        this.snapshotTicks = grownTicks;
        this.snapshotStart = 0;
    }

    /**
     * Grows the ring of the inputs so that it holds a number of ticks from the oldest reachable one on.
     */
    private void ensureInputCapacity(int ticks) {
        int capacity = this.inputs.length;

        if (ticks <= capacity) {
            return;
        }

        while (capacity < ticks) {
            capacity *= 2;
        }

        TickInputs[] grown = new TickInputs[capacity];

        for (int tick = this.getOldestTick(); tick < this.present; tick++) {
            grown[tick & (capacity - 1)] = this.inputs[tick & (this.inputs.length - 1)];
        }

        this.inputs = grown;
    }
}
