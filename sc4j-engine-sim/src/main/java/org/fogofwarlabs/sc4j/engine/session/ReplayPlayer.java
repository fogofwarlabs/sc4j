package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.work.ComputeLane;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.file.PlaybackInputs;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.tick.GameClock;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.SimulationDriver;
import org.fogofwarlabs.sc4j.engine.simulation.TickEffects;
import org.fogofwarlabs.sc4j.engine.simulation.TickInputs;
import org.fogofwarlabs.sc4j.engine.timeline.Timeline;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/**
 * Plays a recorded game back without presentation: the {@link SimulationDriver} of a replay session ({@link SessionFactory#createReplay}).
 * The player runs the game's ticks with the replay's {@link TickInputs} from the game's tick at creation up to the replay's {@link ReplayEnd},
 * paced in real time by its {@link SimulationPacer}.
 * <p>
 * A player with a snapshot interval of {@code 1} or more seeks back where it can: through a {@link Timeline} for a game that can snapshot
 * ({@link Game#canSnapshot()}), or by a restart through the factory of the replay's starts ({@link ReplayStart.Factory}). The timeline is never
 * confirmed; it keeps a snapshot every {@link #getSnapshotInterval() snapshot interval} ticks up to {@link #DEFAULT_SNAPSHOT_BYTE_LIMIT} bytes
 * and checks its restores ({@link Timeline#setRestoreChecked}). The player confirms the effects of every tick it reached
 * ({@link Simulation#confirmEffects}). A seek to a failed tick or an earlier one ends the failure ({@link Simulation#isFailed()}).
 * <p>
 * A forward-only player ({@link #FORWARD_ONLY}) and a player of a game that cannot snapshot run the simulation directly, confirm and record
 * each tick ({@link Simulation#tick}) and have no timeline ({@link #findTimeline()}). Without a factory of starts such a player seeks forward
 * only ({@link #canSeekBack()}). A restart creates a new game at the replay's start and runs the ticks up to the seek's target on it; the
 * listeners ({@link #addListener}) hear the restart and every tick a seek runs.
 * <p>
 * The pause has two modes ({@link PauseMode}): a viewer pause that runs no tick, or a pause that keeps running ticks held paused
 * ({@link GameClock#holdTick()}). Paused ticks count as ticks.
 * <p>
 * A seek runs at once ({@link #seek}) or over several updates ({@link #requestSeek}), each update spending at most the seek budget
 * ({@link #setSeekBudget}) and running at least one tick. The playback runs no tick of its own while a requested seek runs. A seek or restart
 * does not present the ticks it runs ({@link TickEffects#setPresenting}, {@link TickEffects#dropQueued}).
 * <p>
 * A headless run calls {@link #runTick} until {@link #isFinished()}; a client calls {@link #update} with the time between two frames. An update
 * stops when the playback is paused, resumed or sent seeking between two ticks. The player is not thread-safe.
 * <p>
 * The player owns its start: a restart closes the start it replaces, and {@link #close()} closes the last one.
 */
public final class ReplayPlayer implements SimulationDriver, AutoCloseable {
    /**
     * The ticks between two snapshots of a player created without its own interval.
     */
    public static final int DEFAULT_SNAPSHOT_INTERVAL = 1000;
    /**
     * The snapshot interval of a forward-only player: it takes no snapshot, restarts no game, records every tick and seeks forward only.
     */
    public static final int FORWARD_ONLY = 0;
    /**
     * The most bytes the snapshots of a player's timeline hold by default, 256 MiB ({@link Timeline#setSnapshotByteLimit}).
     */
    public static final long DEFAULT_SNAPSHOT_BYTE_LIMIT = 256L * 1024L * 1024L;
    /**
     * The most time in milliseconds one update spends on the ticks of a requested seek, unless a player sets its own.
     */
    public static final long DEFAULT_SEEK_BUDGET = 50L;
    /**
     * The seek target of a player that runs no requested seek.
     */
    public static final int NO_SEEK_TARGET = -1;

    /**
     * The gate of an update without a gate of its host: every tick may run.
     */
    private static final @NotNull BooleanSupplier OPEN_GATE = () -> true;

    /**
     * Says what the pause of a player does.
     */
    public enum PauseMode {
        /**
         * A viewer pause: no tick runs while paused.
         */
        NO_TICKS,
        /**
         * Ticks keep running at the pace of the playback, each held paused: the inputs hand over their commands and only the phases that run
         * while paused run.
         */
        PAUSED_TICKS
    }

    /**
     * Says what a seek back does with the ticks the playback ran held paused ({@link PauseMode#PAUSED_TICKS}).
     */
    public enum SeekBackMode {
        /**
         * A seek back repeats the course of the playback: a tick that ran held paused runs held again. A game that can snapshot restores the
         * nearest snapshot at or before the target and keeps the course after it; a game that cannot restarts and runs the course up to the
         * target.
         */
        REPEAT_HELD_TICKS,
        /**
         * A seek back drops the ticks the playback ran held paused: the game runs only the replay's own ticks up to the target, which then
         * counts the replay's own ticks only. A game that can snapshot restores the nearest snapshot at or before the target or the course's
         * first held tick, whichever is earlier, and drops the course after it; a game that cannot restarts and runs no held tick.
         */
        DROP_HELD_TICKS
    }

    /**
     * Hears what a seek does to the playback: the restart of a game that cannot snapshot and the ticks the seek runs.
     */
    public interface Listener {
        /**
         * Called when a seek back restarted the playback on a new game at the replay's start ({@link ReplayStart.Factory}), before the seek
         * runs the new game's ticks; {@link ReplayPlayer#getSimulation()} returns the new game's simulation. The new journal presents as the
         * previous one did ({@link TickEffects#isPresenting}); effects queued in it until every listener returns are dropped. The player then
         * closes the previous start ({@link ReplayStart#close()}). The default does nothing.
         *
         * @param player       the player
         * @param previousGame the game the playback ran before
         */
        default void onRestarted(@NotNull ReplayPlayer player, @NotNull Game previousGame) {
        }

        /**
         * Called after each tick a seek runs on its way to the target, with the playback at {@link ReplayPlayer#getTick()}. The default does
         * nothing.
         *
         * @param player     the player
         * @param firstTick  the tick the seek's run started at: the playback's tick, the restored tick or the replay's start tick
         * @param targetTick the tick the seek brings the playback to
         */
        default void onSeekProgress(@NotNull ReplayPlayer player, int firstTick, int targetTick) {
        }
    }

    /**
     * Hands over the commands of the replay at a tick held paused: holds the tick, then lets the replay's inputs prepare and submit it.
     */
    private final class HeldInputs implements TickInputs {
        /**
         * Called before every run of a tick, between ticks. The inputs may complete the tick's commands here, such as with predicted ones.
         * <p>
         * Holds the tick paused, then lets the replay's inputs prepare it.
         *
         * @param game the game in its state before the tick
         * @param tick the tick
         */
        @Override
        public void prepare(@NotNull Game game, int tick) {
            game.getClock().holdTick();
            ReplayPlayer.this.inputs.prepare(game, tick);
        }

        /**
         * Hands over the commands of a tick at its command point, in their order.
         * <p>
         * Hands over the commands of the replay's inputs.
         *
         * @param game the game in its state before the tick's commands
         * @param tick the tick
         * @param sink the sink of the commands, which executes them
         */
        @Override
        public void submitInputs(@NotNull Game game, int tick, @NotNull CommandSink sink) {
            ReplayPlayer.this.inputs.submitInputs(game, tick, sink);
        }
    }

    /**
     * Hands over the commands of the running tick of a forward-only playback: the inputs of its simulation.
     */
    private final class RunningInputs implements TickInputs {
        /**
         * Called before every run of a tick, between ticks. The inputs may complete the tick's commands here, such as with predicted ones.
         * <p>
         * Lets the running tick's inputs prepare it.
         *
         * @param game the game in its state before the tick
         * @param tick the tick
         */
        @Override
        public void prepare(@NotNull Game game, int tick) {
            ReplayPlayer.this.running.prepare(game, tick);
        }

        /**
         * Hands over the commands of a tick at its command point, in their order.
         * <p>
         * Hands over the commands of the running tick's inputs.
         *
         * @param game the game in its state before the tick's commands
         * @param tick the tick
         * @param sink the sink of the commands, which executes them
         */
        @Override
        public void submitInputs(@NotNull Game game, int tick, @NotNull CommandSink sink) {
            ReplayPlayer.this.running.submitInputs(game, tick, sink);
        }
    }

    private final ReplayStart.@Nullable Factory starts;
    private final int startTick;

    private @NotNull ReplayStart start;
    private boolean closed;

    private @NotNull Simulation simulation;
    private @NotNull TickInputs inputs;
    private @NotNull ReplayEnd end;

    private final @NotNull PauseMode pauseMode;

    private final @Nullable Timeline timeline;
    private final @NotNull BitSet heldTicks;
    private int presentTick;

    private final @NotNull SimulationPacer pacer;

    private final @NotNull TickInputs heldInputs;
    private final @NotNull TickInputs runningInputs;
    private final @NotNull BooleanSupplier tickRunner;
    private final @NotNull BooleanSupplier pausedTickRunner;

    private final @NotNull List<@NotNull Listener> listeners;

    private @NotNull TickInputs running;
    private @NotNull BooleanSupplier tickGate;
    private boolean paused;

    private @NotNull SeekBackMode seekBackMode;
    private long seekBudget;

    private int seekTarget;
    private int seekFirstTick;

    /**
     * Creates a {@link ReplayPlayer} instance at the game's tick that seeks back, with a snapshot every {@value #DEFAULT_SNAPSHOT_INTERVAL} ticks
     * and a pause that runs no tick.
     *
     * @param game    the game, created from the replay's setup and brought to the replay's start, between ticks
     * @param inputs  the inputs of the replay
     * @param endTick the tick the replay ends at, the first tick it does not run
     * @throws IllegalArgumentException if the end tick lies before the game's tick
     */
    public ReplayPlayer(@NotNull Game game, @NotNull TickInputs inputs, int endTick) {
        this(game, inputs, endTick, DEFAULT_SNAPSHOT_INTERVAL);
    }

    /**
     * Creates a {@link ReplayPlayer} instance at the game's tick with a pause that runs no tick.
     *
     * @param game             the game, created from the replay's setup and brought to the replay's start, between ticks
     * @param inputs           the inputs of the replay
     * @param endTick          the tick the replay ends at, the first tick it does not run
     * @param snapshotInterval the ticks between two snapshots of the timeline, at least {@code 1}, or {@link #FORWARD_ONLY}
     * @throws IllegalArgumentException if the end tick lies before the game's tick or the interval is negative
     */
    public ReplayPlayer(@NotNull Game game, @NotNull TickInputs inputs, int endTick, int snapshotInterval) {
        this(new Simulation(game), inputs, ReplayEnd.atTick(endTick), PauseMode.NO_TICKS, snapshotInterval);
    }

    /**
     * Creates a {@link ReplayPlayer} instance at the game's tick over a simulation without inputs, before its first regular tick; the player
     * binds the simulation's inputs. A game that cannot snapshot plays forward only.
     *
     * @param simulation       the simulation of the game, created from the replay's setup and brought to the replay's start, without inputs
     * @param inputs           the inputs of the replay
     * @param end              where the replay ends
     * @param pauseMode        what the pause does
     * @param snapshotInterval the ticks between two snapshots of a game that can snapshot, at least {@code 1}, or {@link #FORWARD_ONLY}
     * @throws IllegalArgumentException if the end tick is known and lies before the game's tick, or the interval is negative
     * @throws IllegalStateException    if the simulation is bound to its inputs already or ran a regular tick
     */
    public ReplayPlayer(@NotNull Simulation simulation, @NotNull TickInputs inputs, @NotNull ReplayEnd end,
                        @NotNull PauseMode pauseMode, int snapshotInterval) {
        this(new ReplayStart(simulation, inputs, end), null, pauseMode, snapshotInterval);
    }

    /**
     * Creates a {@link ReplayPlayer} instance at the replay's start of a game the factory creates; the player binds the inputs of the start's
     * simulation. A seeking player of a game that cannot snapshot seeks back by a restart on a new start; a forward-only player creates one
     * start only.
     *
     * @param starts           creates the start of the playback over a new game, once now and once for every restart
     * @param pauseMode        what the pause does
     * @param snapshotInterval the ticks between two snapshots of a game that can snapshot, at least {@code 1}, or {@link #FORWARD_ONLY}
     * @throws IOException              if the replay's start does not fit the created game
     * @throws IllegalArgumentException if the end tick is known and lies before the game's tick, or the interval is negative
     * @throws IllegalStateException    if the start's simulation is bound to its inputs already or ran a regular tick
     */
    public ReplayPlayer(ReplayStart.@NotNull Factory starts, @NotNull PauseMode pauseMode, int snapshotInterval) throws IOException {
        this(starts.create(), starts, pauseMode, snapshotInterval);
    }

    /**
     * Creates a {@link ReplayPlayer} instance over a start; a start the player rejects is closed.
     */
    private ReplayPlayer(@NotNull ReplayStart start, ReplayStart.@Nullable Factory starts, @NotNull PauseMode pauseMode, int snapshotInterval) {
        try {
            Simulation startSimulation = start.getSimulation();
            Game game = startSimulation.getGame();
            int firstTick = game.getClock().getTick();
            int endTick = start.getEnd().getTick();

            if (endTick != ReplayEnd.UNKNOWN_TICK && endTick < firstTick) {
                throw Exceptions.newIllegalArgumentException("The replay ends at tick {0}, before its start tick {1}.", endTick, firstTick);
            }

            if (snapshotInterval < FORWARD_ONLY) {
                throw Exceptions.newIllegalArgumentException("Invalid snapshot interval: {0}", snapshotInterval);
            }

            boolean seekingBack = snapshotInterval != FORWARD_ONLY;

            this.starts    = seekingBack ? starts : null;
            this.startTick = firstTick;

            this.start  = start;
            this.closed = false;

            this.simulation = startSimulation;
            this.inputs     = start.getInputs();
            this.end        = start.getEnd();

            this.pauseMode = pauseMode;

            this.timeline    = seekingBack && game.canSnapshot() ? new Timeline(startSimulation, snapshotInterval) : null;
            this.heldTicks   = new BitSet();
            this.presentTick = firstTick;

            this.pacer = new SimulationPacer(game.getClock().getTickRate());

            this.heldInputs       = new HeldInputs();
            this.runningInputs    = new RunningInputs();
            this.tickRunner       = this::runUpdateTick;
            this.pausedTickRunner = this::runUpdatePausedTick;

            this.listeners = new ArrayList<>();

            this.running  = start.getInputs();
            this.tickGate = OPEN_GATE;
            this.paused   = false;

            this.seekBackMode = SeekBackMode.REPEAT_HELD_TICKS;
            this.seekBudget   = DEFAULT_SEEK_BUDGET;

            this.seekTarget    = NO_SEEK_TARGET;
            this.seekFirstTick = firstTick;

            if (this.timeline == null) {
                startSimulation.setInputs(this.runningInputs);
            } else {
                this.timeline.setSnapshotByteLimit(DEFAULT_SNAPSHOT_BYTE_LIMIT);
                this.timeline.setRestoreChecked(true);
            }
        } catch (RuntimeException exception) {
            start.close();

            throw exception;
        }
    }

    /**
     * @return the simulation of the replayed game; a restart replaces it
     */
    @Override
    public @NotNull Simulation getSimulation() {
        return this.simulation;
    }

    /**
     * @return the timeline the player runs the ticks through, or {@code null} for a forward-only player or a game that cannot snapshot
     */
    public @Nullable Timeline findTimeline() {
        return this.timeline;
    }

    /**
     * @return {@code true} if a seek may go back through a timeline or a restart, {@code false} otherwise
     */
    public boolean canSeekBack() {
        return this.timeline != null || this.starts != null;
    }

    /**
     * Sets the compute lane of the driver's data-parallel work, such as the captures of its timeline. The game session that holds the driver
     * sets the lane of its work scope and clears it when it closes.
     * <p>
     * The player's timeline, if any, writes its captures through the lane ({@link Timeline#setCompute}).
     *
     * @param compute the compute lane, or {@code null} to run that work on the calling thread
     */
    @Override
    public void setCompute(@Nullable ComputeLane compute) {
        Timeline current = this.timeline;

        if (current != null) {
            current.setCompute(compute);
        }
    }

    /**
     * @return the pacer of the playback; a restart moves a pacer that follows the game's clock to the new game's clock
     */
    public @NotNull SimulationPacer getPacer() {
        return this.pacer;
    }

    /**
     * @return the inputs of the replay; a restart replaces them by the inputs of the new start
     */
    public @NotNull TickInputs getInputs() {
        return this.inputs;
    }

    /**
     * @return the number of state hash checkpoints so far that did not match ({@link PlaybackInputs#getMismatchCount()}), {@code 0} for inputs that compare none
     */
    public int getMismatchCount() {
        return this.inputs instanceof PlaybackInputs playbackInputs ? playbackInputs.getMismatchCount() : 0;
    }

    /**
     * @return where the replay ends
     */
    public @NotNull ReplayEnd getEnd() {
        return this.end;
    }

    /**
     * @return what the pause does
     */
    public @NotNull PauseMode getPauseMode() {
        return this.pauseMode;
    }

    /**
     * @return {@code true} if the playback is paused, {@code false} otherwise
     */
    public boolean isPaused() {
        return this.paused;
    }

    /**
     * Sets whether the playback is paused; while paused, {@link #update} runs ticks as the {@link PauseMode} says.
     *
     * @param paused whether the playback pauses
     */
    public void setPaused(boolean paused) {
        this.paused = paused;
    }

    /**
     * @return the ticks between two snapshots of the timeline, {@code 0} without timeline
     */
    public int getSnapshotInterval() {
        return this.timeline != null ? this.timeline.getSnapshotInterval() : 0;
    }

    /**
     * @return the first tick of the playback: the game's tick when the player was created
     */
    public int getStartTick() {
        return this.startTick;
    }

    /**
     * @return the first tick the player does not run, or {@link ReplayEnd#UNKNOWN_TICK} if the inputs decide the end
     */
    public int getEndTick() {
        return this.end.getTick();
    }

    /**
     * @return the tick the playback reached, the tick that runs next
     */
    public int getTick() {
        return this.timeline != null ? this.timeline.getTick() : this.simulation.getTick();
    }

    /**
     * @return {@code true} if the playback reached the replay's end, {@code false} otherwise
     */
    public boolean isFinished() {
        return this.end.isReached(this.simulation.getGame(), false);
    }

    /**
     * @return what a seek back does with the ticks the playback ran held paused, {@link SeekBackMode#REPEAT_HELD_TICKS} unless set
     */
    public @NotNull SeekBackMode getSeekBackMode() {
        return this.seekBackMode;
    }

    /**
     * Sets what the next seeks back do with the ticks the playback ran held paused.
     *
     * @param seekBackMode what a seek back does with the held ticks
     */
    public void setSeekBackMode(@NotNull SeekBackMode seekBackMode) {
        this.seekBackMode = seekBackMode;
    }

    /**
     * @return the most time in milliseconds one update spends on the ticks of a requested seek, {@value #DEFAULT_SEEK_BUDGET} unless set
     */
    public long getSeekBudget() {
        return this.seekBudget;
    }

    /**
     * Sets the most time one update spends on the ticks of a requested seek ({@link #requestSeek}). An update runs at least one tick of the
     * seek.
     *
     * @param milliseconds the budget in milliseconds, {@code 0} or more; {@code 0} runs one tick of the seek per update
     * @throws IllegalArgumentException if the budget is negative
     */
    public void setSeekBudget(long milliseconds) {
        if (milliseconds < 0) {
            throw Exceptions.newIllegalArgumentException("Invalid seek budget: {0}", milliseconds);
        }

        this.seekBudget = milliseconds;
    }

    /**
     * @return {@code true} if a requested seek runs, {@code false} otherwise
     */
    public boolean isSeeking() {
        return this.seekTarget != NO_SEEK_TARGET;
    }

    /**
     * @return the tick a requested seek brings the playback to, or {@link #NO_SEEK_TARGET} if none runs
     */
    public int getSeekTarget() {
        return this.seekTarget;
    }

    /**
     * Adds a listener of the seeks. Listeners are called in the order they were added.
     *
     * @param listener the listener
     */
    public void addListener(@NotNull Listener listener) {
        this.listeners.add(listener);
    }

    /**
     * Removes a listener that {@link #addListener} added.
     *
     * @param listener the listener
     */
    public void removeListener(@NotNull Listener listener) {
        this.listeners.remove(listener);
    }


    /**
     * Runs the next tick of the simulation if it may run now.
     * <p>
     * After a seek back, runs the next tick of the kept course, held paused if it ran so; otherwise the next tick of the replay.
     *
     * @return {@code true} if a tick ran, {@code false} at the end of the replay
     * @throws UncheckedIOException if a snapshot does not restore
     */
    @Override
    public boolean runTick() {
        if (this.end.isReached(this.simulation.getGame(), false)) {
            return false;
        }

        Timeline current = this.timeline;
        int tick = this.simulation.getTick();

        if (current != null && current.getTick() < current.getPresentTick()) {
            current.resimulate(1);
        } else if (current == null && tick < this.presentTick && this.heldTicks.get(tick)) {
            this.runNewTick(this.heldInputs);
        } else {
            this.runNewTick(this.inputs);
        }

        return true;
    }

    /**
     * Runs the next tick of the playback held paused ({@link PauseMode#PAUSED_TICKS}). After a seek back the kept course after the playback's
     * tick is dropped first.
     *
     * @return {@code true} if a tick ran, {@code false} if the replay's end lets no paused tick run
     */
    public boolean runPausedTick() {
        if (this.end.isReached(this.simulation.getGame(), true)) {
            return false;
        }

        Timeline current = this.timeline;
        int tick = this.simulation.getTick();

        if (current != null && current.getTick() < current.getPresentTick()) {
            current.truncate();
        } else if (current == null && tick < this.presentTick) {
            this.presentTick = tick;
        }

        this.clearHeldTicks(tick);
        this.runNewTick(this.heldInputs);

        return true;
    }

    /**
     * Plays the ticks that some elapsed time allows through the pacer. A paused playback runs ticks as the {@link PauseMode} says. While a
     * requested seek runs ({@link #requestSeek}), the update runs the seek's ticks for at most the seek budget instead and the pacer gathers no
     * time. The update stops when the playback is paused, resumed or sent seeking during it.
     *
     * @param elapsedMilliseconds the time since the last update in milliseconds
     * @return the number of ticks that ran
     * @throws UncheckedIOException if a snapshot does not restore; a requested seek then ends
     */
    public int update(long elapsedMilliseconds) {
        return this.update(elapsedMilliseconds, OPEN_GATE);
    }

    /**
     * Plays the ticks that some elapsed time allows as {@link #update(long)} does, and asks a gate of the host before each tick. The update
     * stops at the first tick the gate refuses, which counts as a tick that could not run. The gate may pause, resume or seek the playback.
     *
     * @param elapsedMilliseconds the time since the last update in milliseconds
     * @param tickGate            asked before each tick, seek ticks included: {@code true} if the tick may run, {@code false} to stop
     * @return the number of ticks that ran
     * @throws UncheckedIOException if a snapshot does not restore; a requested seek then ends
     */
    public int update(long elapsedMilliseconds, @NotNull BooleanSupplier tickGate) {
        if (this.seekTarget != NO_SEEK_TARGET) {
            return this.runSeekTicks(TimeUnit.MILLISECONDS.toNanos(this.seekBudget), tickGate);
        }

        if (this.paused && this.pauseMode == PauseMode.NO_TICKS) {
            return 0;
        }

        this.tickGate = tickGate;

        try {
            return this.pacer.update(elapsedMilliseconds, this.paused ? this.pausedTickRunner : this.tickRunner);
        } finally {
            this.tickGate = OPEN_GATE;
        }
    }

    /**
     * Brings the game to a tick of the replay at once: forward by running the ticks, back by restoring the nearest earlier snapshot or by a
     * restart, then running the ticks from there as the seek-back mode says ({@link #setSeekBackMode}). A seek to a failed tick or an earlier
     * one ends the failure, unless the playback runs forward only. The ticks the seek runs are not presented. The pacer keeps its speed and the
     * playback its pause. A running requested seek ends.
     * <p>
     * A failed restore leaves the game partly restored.
     *
     * @param tick the tick, limited to the replay's start tick and to its end tick if known
     * @throws IOException                   if a snapshot does not restore or reach its state hash, or a restart's start does not fit its game
     * @throws UnsupportedOperationException if the tick lies before the playback's tick and the playback runs forward only
     */
    public void seek(int tick) throws IOException {
        this.requestSeek(tick);

        try {
            this.runSeekTicks(Long.MAX_VALUE, OPEN_GATE);
        } catch (UncheckedIOException exception) {
            throw exception.getCause();
        }
    }

    /**
     * Starts a seek that the updates run ({@link #update}). A seek back restores the nearest snapshot at or before the target or restarts the
     * game at once, as the seek-back mode says ({@link #setSeekBackMode}); the updates run the ticks up to the target within the seek budget
     * ({@link #setSeekBudget}). A seek to a failed tick or an earlier one ends the failure, unless the playback runs forward only. The seek ends
     * at the target, at the replay's end or at {@link #cancelSeek}; a new seek replaces it. The ticks the seek runs are not presented.
     * <p>
     * A failed restore leaves the game partly restored.
     *
     * @param tick the tick, limited to the replay's start tick and to its end tick if known
     * @throws IOException                   if a snapshot does not restore or reach its state hash, or a restart's start does not fit its game
     * @throws UnsupportedOperationException if the tick lies before the playback's tick and the playback runs forward only
     */
    public void requestSeek(int tick) throws IOException {
        int endTick = this.end.getTick();
        int target = endTick != ReplayEnd.UNKNOWN_TICK ? Math.clamp(tick, this.startTick, endTick) : Math.max(tick, this.startTick);
        Timeline current = this.timeline;
        boolean back = target < this.getTick() || target == this.getTick() && this.simulation.isFailed() && this.canSeekBack();

        this.seekTarget = NO_SEEK_TARGET;

        if (current == null && back) {
            this.restart(target);
        }

        try {
            if (current != null && back) {
                this.rewind(current, target);
            }
        } catch (UncheckedIOException exception) {
            throw exception.getCause();
        }

        if (this.getTick() < target) {
            this.seekTarget    = target;
            this.seekFirstTick = this.getTick();
        }
    }

    /**
     * Ends a requested seek at the tick it reached. Without a requested seek nothing changes.
     */
    public void cancelSeek() {
        this.seekTarget = NO_SEEK_TARGET;
    }

    /**
     * Restores the nearest snapshot at or before a target before the playback's tick and keeps the course after it. With
     * {@link SeekBackMode#DROP_HELD_TICKS} it restores at or before the first held tick if that is earlier and drops the course after it.
     */
    private void rewind(@NotNull Timeline current, int target) {
        int firstHeldTick = this.heldTicks.nextSetBit(this.startTick);

        if (this.seekBackMode == SeekBackMode.REPEAT_HELD_TICKS || firstHeldTick < 0) {
            current.rewind(current.findSnapshotTick(target));

            return;
        }

        current.rewind(current.findSnapshotTick(Math.min(target, firstHeldTick)));
        current.truncate();

        this.clearHeldTicks(current.getTick());
    }

    /**
     * Restarts the playback on a new game at the replay's start, notifies the listeners and closes the previous start. A new start the player
     * rejects is closed and the playback stays on the previous one.
     */
    private void restart(int target) throws IOException {
        ReplayStart.Factory factory = this.starts;

        if (factory == null) {
            throw Exceptions.newUnsupportedOperationException("The playback runs forward only, not back to tick {0}.", target);
        }

        ReplayStart start = factory.create();
        Simulation restarted = start.getSimulation();

        try {
            int firstTick = restarted.getGame().getClock().getTick();

            if (firstTick != this.startTick) {
                throw Exceptions.newIOException("The restarted game starts at tick {0}, not at the replay's start tick {1}.", firstTick,
                                                this.startTick);
            }

            restarted.setInputs(this.runningInputs);
        } catch (IOException | RuntimeException exception) {
            start.close();

            throw exception;
        }

        restarted.getEffects().setPresenting(this.simulation.getEffects().isPresenting());

        ReplayStart previousStart = this.start;
        Game previousGame = this.simulation.getGame();

        this.start      = start;
        this.simulation = restarted;
        this.inputs     = start.getInputs();
        this.end        = start.getEnd();
        this.running    = start.getInputs();

        if (this.pacer.getGameClock() == previousGame.getClock()) {
            this.pacer.setGameClock(restarted.getGame().getClock());
        }

        if (this.seekBackMode == SeekBackMode.DROP_HELD_TICKS) {
            this.presentTick = this.startTick;
            this.heldTicks.clear();
        }

        try {
            for (int index = 0; index < this.listeners.size(); index++) {
                this.listeners.get(index).onRestarted(this, previousGame);
            }
        } finally {
            previousStart.close();
        }

        restarted.getEffects().dropQueued();
    }

    /**
     * Runs one tick of a paced update if the gate allows it, the playback still runs and no seek was requested.
     */
    private boolean runUpdateTick() {
        return this.tickGate.getAsBoolean() && !this.paused && this.seekTarget == NO_SEEK_TARGET && this.runTick();
    }

    /**
     * Runs one paused tick of a paced update if the gate allows it, the playback is still paused and no seek was requested.
     */
    private boolean runUpdatePausedTick() {
        return this.tickGate.getAsBoolean() && this.paused && this.seekTarget == NO_SEEK_TARGET && this.runPausedTick();
    }

    /**
     * Runs the ticks of the requested seek within the budget, at least one, without presenting them. Reaching the target or the replay's end, or
     * a failed restore, ends the seek; a listener that requests another seek or cancels this one stops the run.
     */
    private int runSeekTicks(long budgetNanoseconds, @NotNull BooleanSupplier tickGate) {
        long start = System.nanoTime();
        int target = this.seekTarget;
        boolean presenting = this.simulation.getEffects().isPresenting();
        int ran = 0;

        this.simulation.getEffects().setPresenting(false);

        try {
            while (this.seekTarget == target && this.getTick() < target && (ran == 0 || System.nanoTime() - start < budgetNanoseconds) &&
                   tickGate.getAsBoolean() && this.seekTarget == target && this.runTick()) {
                ran++;
                this.notifySeekProgress(this.seekFirstTick, target);
            }
        } catch (UncheckedIOException exception) {
            this.seekTarget = NO_SEEK_TARGET;

            throw exception;
        } finally {
            this.simulation.getEffects().setPresenting(presenting);
        }

        if (this.seekTarget == target && (this.getTick() >= target || this.isFinished())) {
            this.seekTarget = NO_SEEK_TARGET;
        }

        return ran;
    }

    /**
     * Forgets which ticks from a tick on ran held paused.
     */
    private void clearHeldTicks(int firstTick) {
        this.heldTicks.clear(firstTick, Math.max(firstTick, this.heldTicks.length()));
    }

    private void notifySeekProgress(int firstTick, int targetTick) {
        for (int index = 0; index < this.listeners.size(); index++) {
            this.listeners.get(index).onSeekProgress(this, firstTick, targetTick);
        }
    }

    /**
     * Runs a new tick at the present with its inputs, through the timeline or the simulation, confirms its effects and notes whether it ran held
     * paused.
     */
    private void runNewTick(@NotNull TickInputs tickInputs) {
        Timeline current = this.timeline;
        int tick = this.simulation.getTick();

        this.heldTicks.set(tick, tickInputs == this.heldInputs);

        if (current != null) {
            current.advance(tickInputs);
            this.simulation.confirmEffects(current.getPresentTick());

            return;
        }

        this.presentTick = Math.max(this.presentTick, tick + 1);
        this.running     = tickInputs;

        try {
            this.simulation.tick();
        } finally {
            this.running = this.inputs;
        }

        this.simulation.confirm(this.simulation.getTick());
    }


    /**
     * Closes the playback's current start ({@link ReplayStart#close()}). The player is not run afterwards; a second close does nothing.
     */
    @Override
    public void close() {
        if (this.closed) {
            return;
        }

        this.closed = true;

        this.start.close();
    }
}
