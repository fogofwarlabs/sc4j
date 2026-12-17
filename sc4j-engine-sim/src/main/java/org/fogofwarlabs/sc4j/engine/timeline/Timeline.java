package org.fogofwarlabs.sc4j.engine.timeline;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.work.ComputeLane;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.tick.GameClock;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.TickEffects;
import org.fogofwarlabs.sc4j.engine.simulation.TickInputs;
import org.fogofwarlabs.sc4j.engine.simulation.TickListener;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotPartListener;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotSubject;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayDeque;

/**
 * Runs one game along a timeline of ticks that it can rewind and run again. The timeline runs the ticks through the game's
 * {@link Simulation}, unrecorded ({@link Simulation#tickUnrecorded}), with each tick's {@link TickInputs}, and keeps the inputs of every tick
 * it can still reach. Before a run of a tick whose inputs are not confirmed, it captures the game into a reused {@link StateSnapshotBuffer}:
 * every {@link #getSnapshotInterval()}-th tick and any tick without a snapshot within one interval before it. With checked restores
 * ({@link #setRestoreChecked}), a capture keeps the tick's state hash and a restore checks it
 * ({@link Simulation#restore(StateSnapshotBuffer, boolean)}).
 * <ul>
 *     <li>{@link #advance} runs the next new tick with its inputs;</li>
 *     <li>{@link #setInputs} replaces the inputs of a tick; a tick that ran becomes dirty;</li>
 *     <li>{@link #resimulate} restores the nearest snapshot at or before the first dirty tick and runs the ticks up to the present again, at
 *     most a budget of ticks per call;</li>
 *     <li>{@link #rewind} restores the nearest snapshot at or before a tick and runs the ticks up to it;</li>
 *     <li>{@link #confirm} makes the inputs of the ticks below a count final, releases the snapshots no rewind needs and confirms the ticks in
 *     the simulation;</li>
 *     <li>{@link #truncate} drops the ticks after the game's tick ({@link Simulation#dropCourse}).</li>
 * </ul>
 * A capture copies the parts whose revision did not change from the newest kept snapshot ({@link SnapshotContributor#getSnapshotRevision()}).
 * With a compute lane ({@link #setCompute}), a capture writes its batches of parts that can be written concurrently through the lane
 * ({@link StateSnapshotBuffer#capture(SnapshotSubject, boolean, StateSnapshotBuffer, SnapshotPartListener, ComputeLane)}); the buffers stay the
 * timeline's own. The timeline measures its captures, restores, simulation and snapshot bytes in its {@link TimelineCosts}. A re-simulation or
 * a rewind ends with {@link Simulation#applyLiveInputs}. The simulation's {@link TickListener}s and {@link TickEffects} journal follow every
 * run and restore.
 * <p>
 * With a snapshot byte limit ({@link #setSnapshotByteLimit}), the timeline thins its snapshots past the limit: it releases the snapshot
 * between the oldest and the newest one whose neighbours lie closest together relative to its age, so older snapshots lie further apart. The
 * oldest and the newest snapshot stay.
 * <p>
 * Released snapshots leave their buffers as spare buffers for the next captures. A confirm or a thinning drops the spare buffers beyond the
 * snapshots of the rewind depth ({@link #setRewindDepth}) less the kept snapshots, plus {@value #SPARE_BUFFERS}.
 * <p>
 * With a capture sample interval ({@link #setCaptureSampleTicks}), a run of a tick that captures no snapshot measures a capture into a spare
 * buffer once that many ticks ran since the last capture, so the capture costs stay current while the inputs of the ticks are final before
 * they run. The sample keeps no snapshot. With a capture sample share ({@link #setCaptureSamplePercent}), a sample also waits until the tick
 * time ({@link GameClock#getTickRate()}) of the ticks since the last capture reaches the capture time divided by that share, so the samples
 * take at most that share of the tick time. The capture time is the shorter of the last capture's time and the average capture time.
 * <p>
 * {@link #warmUpRestores} restores the game's present state a number of times, unmeasured, so that the code of a restore is compiled before the
 * first rollback.
 * <p>
 * A timeline of a game that cannot snapshot ({@link Game#canSnapshot()}) works only while the inputs of every tick are final before it runs;
 * a capture fails with an {@link IllegalStateException} that names the system that cannot snapshot.
 * <p>
 * A tick that fails ({@link Simulation#isFailed()}) stops the timeline at that tick. A rewind or re-simulation that restores a snapshot at or
 * before the failed tick clears the failure.
 * <p>
 * Determinism contract: the simulation state is complete in the game's snapshot, and the inputs of a tick depend only on the tick and the
 * game. The timeline is not thread-safe.
 */
public final class Timeline {
    /**
     * The default ticks between two snapshots: a snapshot before every tick.
     */
    public static final int DEFAULT_SNAPSHOT_INTERVAL = 1;

    /**
     * The snapshot tick {@link #findSnapshotTick} gives when the timeline holds no snapshot at or before a tick.
     */
    public static final int NO_SNAPSHOT_TICK = -1;

    /**
     * The snapshot byte limit that thins no snapshot.
     */
    public static final long NO_SNAPSHOT_BYTE_LIMIT = Long.MAX_VALUE;

    /**
     * The default rewind depth: only the snapshot at or before the first tick whose inputs may still change.
     */
    public static final int NO_REWIND_DEPTH = 0;
    /**
     * The spare buffers a timeline keeps beyond the snapshots of its rewind depth.
     */
    public static final int SPARE_BUFFERS = 1;

    /**
     * The capture sample interval that measures no capture beyond the snapshots.
     */
    public static final int NO_CAPTURE_SAMPLES = 0;
    /**
     * The capture sample share that spaces the capture samples by the capture sample interval only.
     */
    public static final int NO_CAPTURE_SAMPLE_PERCENT = 0;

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
     * The percent of the whole tick time.
     */
    private static final long PERCENT = 100L;

    /**
     * Hands over the commands of the running tick to the timeline's simulation.
     */
    private final class RunningInputs implements TickInputs {
        /**
         * Hands over the commands of a tick at its command point, in their order.
         * <p>
         * Hands over the commands of the running tick's inputs.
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

    private int snapshotInterval;
    private long snapshotByteLimit;
    private int rewindDepth;
    private boolean restoreChecked;
    private int captureSampleTicks;
    private int captureSamplePercent;
    private volatile @Nullable ComputeLane compute;

    private final @NotNull Simulation simulation;
    private final @NotNull TimelineCosts costs;
    private final @NotNull SnapshotPartListener partCostListener;

    private @Nullable TickInputs @NotNull [] inputs;

    private @Nullable StateSnapshotBuffer @NotNull [] snapshots;
    private int @NotNull [] snapshotTicks;
    private int snapshotStart;
    private int snapshotCount;
    private final @NotNull ArrayDeque<@NotNull StateSnapshotBuffer> spareBuffers;

    private int capturedTick;
    private long capturedNanos;

    private int tick;
    private int present;
    private int confirmed;
    private int dirty;

    private @Nullable TickInputs running;

    private int snapshotCaptureCount;

    /**
     * Creates a {@link Timeline} instance of a game between ticks with {@link #DEFAULT_SNAPSHOT_INTERVAL}. The timeline starts at the game's
     * tick; the ticks before it are confirmed.
     *
     * @param game the game, whose simulation the timeline creates
     */
    public Timeline(@NotNull Game game) {
        this(game, DEFAULT_SNAPSHOT_INTERVAL);
    }

    /**
     * Creates a {@link Timeline} instance of a game between ticks. The timeline starts at the game's tick; the ticks before it are confirmed.
     *
     * @param game             the game, whose simulation the timeline creates
     * @param snapshotInterval the ticks between two snapshots, at least {@code 1}
     * @throws IllegalArgumentException if the interval is below {@code 1}
     */
    public Timeline(@NotNull Game game, int snapshotInterval) {
        this(new Simulation(game), snapshotInterval);
    }

    /**
     * Creates a {@link Timeline} instance over a simulation created without inputs, before its first regular tick. The timeline sets the
     * simulation's inputs and starts at the game's tick; the ticks before it are confirmed.
     *
     * @param simulation       the simulation of the game, created without inputs
     * @param snapshotInterval the ticks between two snapshots, at least {@code 1}
     * @throws IllegalArgumentException if the interval is below {@code 1}
     * @throws IllegalStateException    if the simulation is bound to its inputs already or ran a regular tick
     */
    public Timeline(@NotNull Simulation simulation, int snapshotInterval) {
        if (snapshotInterval < 1) {
            throw Exceptions.newIllegalArgumentException("Invalid snapshot interval: {0}", snapshotInterval);
        }

        Game game = simulation.getGame();

        simulation.setInputs(new RunningInputs());

        this.snapshotInterval     = snapshotInterval;
        this.snapshotByteLimit    = NO_SNAPSHOT_BYTE_LIMIT;
        this.rewindDepth          = NO_REWIND_DEPTH;
        this.restoreChecked       = false;
        this.captureSampleTicks   = NO_CAPTURE_SAMPLES;
        this.captureSamplePercent = NO_CAPTURE_SAMPLE_PERCENT;
        this.compute              = null;

        this.simulation       = simulation;
        this.costs            = new TimelineCosts(this);
        this.partCostListener = this.costs::addPart;

        this.inputs = new TickInputs[INITIAL_CAPACITY];

        this.snapshots     = new StateSnapshotBuffer[INITIAL_CAPACITY];
        this.snapshotTicks = new int[INITIAL_CAPACITY];
        this.snapshotStart = 0;
        this.snapshotCount = 0;
        this.spareBuffers  = new ArrayDeque<>();

        this.capturedTick  = game.getClock().getTick();
        this.capturedNanos = TimelineCosts.UNKNOWN;

        this.tick      = game.getClock().getTick();
        this.present   = this.tick;
        this.confirmed = this.tick;
        this.dirty     = NO_TICK;

        this.running = null;

        this.snapshotCaptureCount = 0;
    }

    /**
     * @return the ticks between two snapshots
     */
    public int getSnapshotInterval() {
        return this.snapshotInterval;
    }

    /**
     * Sets the ticks between two snapshots from the next capture on. The snapshots the timeline holds stay.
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
     * Sets the most bytes the kept snapshots hold ({@link TimelineCosts#getSnapshotBytes()}). Past it, the timeline thins its snapshots, at
     * once and after every capture.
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
     * @return the most ticks the owner runs past the confirmed ticks, {@link #NO_REWIND_DEPTH} unless set
     */
    public int getRewindDepth() {
        return this.rewindDepth;
    }

    /**
     * Sets the most ticks the owner runs past the confirmed ticks. The timeline keeps spare buffers for the snapshots of that depth less the
     * kept snapshots, plus {@value #SPARE_BUFFERS}, and drops the spare buffers beyond them at once.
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
     * @return {@code true} if the captures keep the state hash of their tick and the restores check it, {@code false} otherwise
     */
    public boolean isRestoreChecked() {
        return this.restoreChecked;
    }

    /**
     * Sets whether the captures from the next one on keep the state hash of their tick, which a restore of the snapshot then checks
     * ({@link Simulation#restore(StateSnapshotBuffer, boolean)}). A snapshot without the state hash restores without check.
     *
     * @param restoreChecked {@code true} to check the restores, {@code false} to compute no state hash for them
     */
    public void setRestoreChecked(boolean restoreChecked) {
        this.restoreChecked = restoreChecked;
    }

    /**
     * @return the ticks after the last capture at which a capture sample runs, {@link #NO_CAPTURE_SAMPLES} unless set
     */
    public int getCaptureSampleTicks() {
        return this.captureSampleTicks;
    }

    /**
     * Sets the ticks after the last capture at which a run of a tick that captures no snapshot measures a capture into a spare buffer, which
     * keeps the capture costs current ({@link TimelineCosts#getCaptureNanos()}).
     *
     * @param ticks the ticks, at least {@code 1}, or {@link #NO_CAPTURE_SAMPLES} for none
     * @throws IllegalArgumentException if the ticks are negative
     * @throws IllegalStateException    if the ticks are not {@link #NO_CAPTURE_SAMPLES} and the game cannot snapshot
     */
    public void setCaptureSampleTicks(int ticks) {
        if (ticks < 0) {
            throw Exceptions.newIllegalArgumentException("Invalid capture sample ticks: {0}", ticks);
        }

        if (ticks != NO_CAPTURE_SAMPLES && !this.simulation.getGame().canSnapshot()) {
            throw Exceptions.newIllegalStateException("A game that cannot snapshot measures no capture.");
        }

        this.captureSampleTicks = ticks;
    }

    /**
     * @return the share of the tick time that the capture samples take at most, in percent, {@link #NO_CAPTURE_SAMPLE_PERCENT} unless set
     */
    public int getCaptureSamplePercent() {
        return this.captureSamplePercent;
    }

    /**
     * Sets the share of the tick time that the capture samples take at most: a sample waits at least the capture sample interval
     * ({@link #setCaptureSampleTicks}) and until the tick time of the ticks since the last capture reaches the capture time divided by the share.
     *
     * @param percent the share in percent, from {@code 1} to {@code 100}, or {@link #NO_CAPTURE_SAMPLE_PERCENT} for the interval only
     * @throws IllegalArgumentException if the share is negative or above {@code 100}
     */
    public void setCaptureSamplePercent(int percent) {
        if (percent < 0 || percent > PERCENT) {
            throw Exceptions.newIllegalArgumentException("Invalid capture sample share: {0} %", percent);
        }

        this.captureSamplePercent = percent;
    }

    /**
     * @return the compute lane that writes the parts of the captures, or {@code null} if they are written on the calling thread
     */
    public @Nullable ComputeLane findCompute() {
        return this.compute;
    }

    /**
     * Sets the compute lane that writes the batches of parts of the next captures that can be written concurrently.
     *
     * @param compute the compute lane, or {@code null} to write every part on the calling thread
     */
    public void setCompute(@Nullable ComputeLane compute) {
        this.compute = compute;
    }

    /**
     * @return the simulation of the game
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
     * @return the tick that runs next
     */
    public int getTick() {
        return this.tick;
    }

    /**
     * @return the present tick that a re-simulation reaches, {@link #getTick()} or later
     */
    public int getPresentTick() {
        return this.present;
    }

    /**
     * @return the number of ticks whose inputs are final, the first tick whose inputs may still change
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
     * @return {@code true} if a tick that ran got other inputs since, {@code false} otherwise
     */
    public boolean isDirty() {
        return this.dirty != NO_TICK;
    }

    /**
     * @return the number of snapshots the timeline holds
     */
    public int getSnapshotCount() {
        return this.snapshotCount;
    }

    /**
     * @return the number of snapshot captures so far, without the capture samples ({@link #setCaptureSampleTicks})
     */
    public int getSnapshotCaptureCount() {
        return this.snapshotCaptureCount;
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
     * Finds the nearest snapshot at or before a tick.
     *
     * @param tick the tick
     * @return the tick of the newest snapshot the timeline holds at or before the tick, or {@link #NO_SNAPSHOT_TICK} if it holds none there
     */
    public int findSnapshotTick(int tick) {
        int index = this.findSnapshot(tick);

        return index >= 0 ? this.getSnapshotTick(index) : NO_SNAPSHOT_TICK;
    }

    /**
     * Tests whether the timeline holds a snapshot of a tick with the tick's state hash ({@link #isRestoreChecked()}).
     *
     * @param tick the tick
     * @return {@code true} if the timeline holds a snapshot of the tick with its state hash, {@code false} otherwise
     */
    public boolean hasSnapshotHash(int tick) {
        StateSnapshotBuffer snapshot = this.findTickSnapshot(tick);

        return snapshot != null && snapshot.isHashed();
    }

    /**
     * Returns the state hash of the snapshot of a tick, taken before the tick's commands.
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
     * Runs the next new tick at the present with its inputs and keeps the inputs.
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
     * Replaces the inputs of a tick of the timeline. A tick that ran becomes dirty, also for the same inputs object; the next
     * {@link #resimulate} runs it again.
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
     * Brings the game up to the present: restores the nearest snapshot at or before the first dirty tick, if any, and runs the ticks up to the
     * present, at most a budget of ticks per call. Each call ends with {@link Simulation#applyLiveInputs}.
     *
     * @param budget the most ticks this call runs, at least {@code 1}
     * @return {@code true} if the game reached the present, {@code false} if the re-simulation continues at the next call
     * @throws IllegalArgumentException if the budget is below {@code 1}
     * @throws IllegalStateException    if the timeline holds no snapshot at or before the dirty tick, or the local state rebuild of a checked restore changes the state hash
     * @throws UncheckedIOException     if a snapshot does not restore or a checked restore misses the snapshot's state hash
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
            remaining--;
        }

        this.simulation.applyLiveInputs();

        return true;
    }

    /**
     * Brings the game to a tick of the timeline. If the game is past the tick, or the earlier dirty tick, or failed at it
     * ({@link Simulation#isFailed()}), restores the nearest snapshot at or before it; then runs the ticks up to it. The later ticks stay. Ends
     * with {@link Simulation#applyLiveInputs}.
     *
     * @param tick the tick, from {@link #getOldestTick()} up to {@link #getPresentTick()}
     * @throws IllegalArgumentException if the tick is outside the timeline
     * @throws IllegalStateException    if the timeline holds no snapshot at or before the restored tick, or the local state rebuild of a checked restore changes the state hash
     * @throws UncheckedIOException     if a snapshot does not restore or a checked restore misses the snapshot's state hash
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
        }

        this.simulation.applyLiveInputs();
    }

    /**
     * Makes the inputs of the ticks below a count final. The timeline releases the snapshots that no rewind needs and confirms the ticks that
     * ran with final inputs in the simulation ({@link Simulation#confirm}).
     *
     * @param ticks the number of ticks whose inputs are final; a count lower than the current one changes nothing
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
     * Measures a capture of the game into a spare buffer as a capture sample does ({@link #setCaptureSampleTicks}) and restores the capture a
     * number of times, so that the code of a restore is compiled before the first rollback. Each restore brings the game back to the state it has,
     * without state hash check ({@link StateSnapshotBuffer#restore(SnapshotSubject, boolean)}). The simulation's listeners are not called, the
     * costs do not measure the restores, and the snapshots and ticks of the timeline stay.
     *
     * @param restores the number of restores, {@code 0} or more
     * @throws IllegalArgumentException if the number is negative
     * @throws IllegalStateException    if the game cannot snapshot
     * @throws UncheckedIOException     if the capture does not restore
     */
    public void warmUpRestores(int restores) {
        if (restores < 0) {
            throw Exceptions.newIllegalArgumentException("Invalid warm-up restores: {0}", restores);
        }

        if (restores == 0) {
            return;
        }

        Game game = this.simulation.getGame();

        this.sampleCapture(game, this.tick);

        StateSnapshotBuffer buffer = this.spareBuffers.getFirst();

        try {
            for (int index = 0; index < restores; index++) {
                buffer.restore(game, false);
            }
        } catch (IOException exception) {
            throw Exceptions.newUncheckedIOException(exception);
        }
    }

    /**
     * Drops the ticks after the game's tick: the present becomes the game's tick, the later snapshots are released and the simulation drops
     * the course ({@link Simulation#dropCourse}). The next {@link #advance} runs a new tick there.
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
     * Runs the tick {@link #tick}: prepares it ({@link Simulation#prepareTick}) and its inputs, captures a snapshot if needed and runs the tick
     * unrecorded.
     */
    private void runTick() {
        Game game = this.simulation.getGame();
        int tick = this.tick;
        boolean resimulated = tick < this.present;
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
        } else if (this.captureSampleTicks != NO_CAPTURE_SAMPLES && tick - this.capturedTick >= this.computeSampleTicks(game)) {
            this.sampleCapture(game, tick);
        }

        long start = System.nanoTime();

        this.running = tickInputs;

        try {
            this.simulation.tickUnrecorded();
        } finally {
            this.running = null;
        }

        long nanos = System.nanoTime() - start;

        if (resimulated) {
            this.costs.addResimulation(nanos);
        } else {
            this.costs.addSimulation(nanos);
        }

        this.tick    = game.getClock().getTick();
        this.present = Math.max(this.present, this.tick);

        this.releaseSnapshots();
        this.simulation.confirm(Math.min(this.confirmed, this.getOldestTick()));
    }

    /**
     * Restores the nearest snapshot at or before a tick, checked if the snapshot holds its state hash, and releases the later ones.
     */
    private void restore(int target) {
        int index = this.findSnapshot(target);

        if (index < 0) {
            throw Exceptions.newIllegalStateException("The timeline holds no snapshot at or before tick {0}.", target);
        }

        StateSnapshotBuffer snapshot = this.requireSnapshot(index);
        long start = System.nanoTime();

        try {
            this.simulation.restore(snapshot, snapshot.isHashed());
        } catch (IOException exception) {
            throw Exceptions.newUncheckedIOException(exception);
        }

        this.costs.addRestore(System.nanoTime() - start);

        this.releaseSnapshotsFrom(index + 1);

        this.tick  = this.simulation.getTick();
        this.dirty = NO_TICK;
    }

    /**
     * Tests whether a run of a tick captures its snapshot: at every snapshot interval and when no snapshot lies within one interval before the
     * tick, unless the timeline holds one of the tick.
     */
    private boolean isCaptureTick(int tick) {
        int newest = this.snapshotCount > 0 ? this.getSnapshotTick(this.snapshotCount - 1) : NO_SNAPSHOT;

        if (newest == tick) {
            return false;
        }

        return tick % this.snapshotInterval == 0 || newest <= tick - this.snapshotInterval;
    }

    /**
     * Captures the game before a tick into the next slot of the snapshot ring, using a spare buffer if one exists, and thins the snapshots.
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
            snapshot = new StateSnapshotBuffer(System::nanoTime);

            this.costs.addBuffer(snapshot.getCapacity());
        }

        this.snapshots[slot] = snapshot;

        this.measureCapture(game, tick, snapshot);

        this.snapshotTicks[slot] = tick;
        this.snapshotCount++;
        this.snapshotCaptureCount++;
        this.costs.addSnapshotBytes(snapshot.getSize());

        if (tick == this.present) {
            this.costs.addNewTickCapture();
        }

        this.thinSnapshots();
    }

    /**
     * Returns the ticks after the last capture at which a capture sample runs: the capture sample interval, or with a capture sample share the
     * ticks whose tick time reaches the shorter of the last and the average capture time divided by the share, if more.
     */
    private long computeSampleTicks(@NotNull Game game) {
        if (this.captureSamplePercent == NO_CAPTURE_SAMPLE_PERCENT || this.capturedNanos == TimelineCosts.UNKNOWN) {
            return this.captureSampleTicks;
        }

        long captureNanos = Math.min(this.capturedNanos, this.costs.getCaptureNanos());
        long shareNanos = Math.max(1L, game.getClock().getTickRate().toNanoseconds(1L) * this.captureSamplePercent / PERCENT);

        return Math.max(this.captureSampleTicks, (captureNanos + shareNanos - 1L) / shareNanos);
    }

    /**
     * Measures a capture of the game before a tick into a spare buffer, which stays a spare buffer.
     */
    private void sampleCapture(@NotNull Game game, int tick) {
        StateSnapshotBuffer buffer = this.spareBuffers.pollFirst();

        if (buffer == null) {
            buffer = new StateSnapshotBuffer(System::nanoTime);

            this.costs.addBuffer(buffer.getCapacity());
        }

        this.measureCapture(game, tick, buffer);

        this.spareBuffers.addFirst(buffer);
    }

    /**
     * Captures the game before a tick into a buffer with the newest kept snapshot as the reference, and adds the capture's time and bytes to
     * the costs.
     */
    private void measureCapture(@NotNull Game game, int tick, @NotNull StateSnapshotBuffer buffer) {
        int capacity = buffer.getCapacity();
        StateSnapshotBuffer reference = this.snapshotCount > 0 ? this.requireSnapshot(this.snapshotCount - 1) : null;
        long start = System.nanoTime();

        buffer.capture(game, this.restoreChecked, reference, this.partCostListener, this.compute);

        long nanos = System.nanoTime() - start;

        this.costs.addCapture(nanos, buffer.getSize());
        this.costs.addBufferBytes(buffer.getCapacity() - capacity);

        this.capturedTick  = tick;
        this.capturedNanos = nanos;
    }

    /**
     * Thins the snapshots while their bytes exceed the limit: releases, one at a time, the inner snapshot with the smallest ratio of the ticks
     * between its neighbours to the ticks from it to the newest snapshot, the oldest on a tie. Then drops the surplus spare buffers.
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
     * Releases an inner snapshot to the spare buffers and moves the later snapshots up in the ring order.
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
     * Releases the snapshots from an index in the ring order on to the spare buffers.
     */
    private void releaseSnapshotsFrom(int index) {
        for (int released = index; released < this.snapshotCount; released++) {
            this.releaseBuffer(released);
        }

        this.snapshotCount = index;
    }

    /**
     * Releases the snapshots that no rewind needs: those before the newest snapshot at or before the first tick whose inputs may still change,
     * and that one too when it lies one snapshot interval or more before that tick and no later tick ran. Then drops the surplus spare buffers.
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
     * Moves the buffer of a kept snapshot, by its index in the ring order, to the front of the spare buffers and removes its bytes from the kept
     * bytes.
     */
    private void releaseBuffer(int index) {
        int slot = this.toSnapshotSlot(index);
        StateSnapshotBuffer buffer = this.requireSnapshot(index);

        this.costs.removeSnapshotBytes(buffer.getSize());

        this.snapshots[slot] = null;
        this.spareBuffers.addFirst(buffer);
    }

    /**
     * Drops the oldest spare buffers beyond the snapshots of the rewind depth less the kept snapshots, plus {@value #SPARE_BUFFERS}.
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
     * Grows the ring of the inputs to hold a number of ticks from the oldest reachable one on.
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
