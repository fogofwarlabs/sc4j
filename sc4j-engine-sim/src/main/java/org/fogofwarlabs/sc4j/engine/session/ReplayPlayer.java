package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.file.PlaybackInputs;
import org.fogofwarlabs.sc4j.engine.game.Game;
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
 * Plays a recorded game back without any presentation: the {@link SimulationDriver} of a replay session
 * ({@link SessionFactory#createReplay}). The player runs the game's ticks with the replay's {@link TickInputs} (for an engine replay its
 * {@link org.fogofwarlabs.sc4j.engine.replay.ReplayInputs}, which also compare the recorded checkpoints) from the game's tick when the player
 * is created up to the replay's {@link ReplayEnd}, a tick known up front or a state the inputs decide, and paces them in real time with its
 * {@link SimulationPacer}: play, pause and speed.
 * <p>
 * The snapshot interval the player is created with chooses whether a seek may go back. A player with an interval of {@code 1} or more seeks back
 * where it can: through a {@link Timeline} for a game that can snapshot ({@link Game#canSnapshot()}), or by a restart for a player created with the
 * factory of the replay's starts. Through a timeline, {@link #seek} brings the game to any tick of the replay, forward by running the ticks, back by
 * restoring the nearest earlier snapshot and running the ticks from there. The inputs of a replay never change, so the player never confirms its
 * timeline: the timeline keeps a snapshot every {@link #getSnapshotInterval() snapshot interval} ticks, at most {@link #DEFAULT_SNAPSHOT_BYTE_LIMIT}
 * bytes of them unless the owner sets another limit ({@link Timeline#setSnapshotByteLimit}), past which it thins the older ones and keeps the start
 * snapshot, and a reference to the inputs for every tick it ran. The timeline checks its restores ({@link Timeline#setRestoreChecked}): every
 * snapshot keeps the state hash of its tick, and a seek back fails when the restored game does not reach it. The player confirms the effects of
 * every tick it reached in the simulation's journal ({@link Simulation#confirmEffects}), so the effects of a tick that runs again after a seek play
 * again. A seek to a failed tick or an earlier one ends the failure ({@link Simulation#isFailed()}) and plays on from there; the same inputs fail
 * the same tick again.
 * <p>
 * A forward-only player ({@link #FORWARD_ONLY} as its interval), whatever the game can do, and a player of a game that cannot snapshot run the
 * simulation directly and confirm each tick ({@link #findTimeline()} is {@code null}). A seeking player created with the factory of the replay's
 * starts ({@link ReplayStart.Factory}) seeks back a game that cannot snapshot by a restart: it creates a new game at the replay's start through the
 * factory, since only the mod that created the game (its setup ticks, initializers, start snapshot, and inputs with their own stream position) can
 * create it again, and runs the ticks up to the seek's target on it, the ticks that ran held paused held again, so that the restarted game takes the
 * course of the first one up to the furthest tick it reached; a player that drops the held ticks on a seek back
 * ({@link SeekBackMode#DROP_HELD_TICKS}) runs only the replay's own ticks on the restarted game. The listeners ({@link #addListener}) hear the
 * restart, so that whatever shows the game moves to the new one, and every tick a seek runs, so that a long seek can show its progress. A
 * forward-only player, and a player of a game that cannot snapshot created over one simulation, seek forward only ({@link #canSeekBack()}). Each tick
 * of a playback without timeline runs once with final inputs, so the simulation records it ({@link Simulation#tick}): a
 * {@link org.fogofwarlabs.sc4j.engine.simulation.TickRecorder} of the simulation hears every tick of the playback, paused ticks included. A live game
 * that records its replay and a headless run take a forward-only player. A playback through a timeline runs its ticks unrecorded, since a seek back
 * runs them again, and captures a snapshot every interval.
 * <p>
 * A replay format creates the player of its replays ({@link org.fogofwarlabs.sc4j.engine.file.GamePlayback#createPlayer}) with the factory of
 * its starts and the snapshot interval its caller asks for, {@link #FORWARD_ONLY} for a headless run: by default over the replay's inputs up to
 * its end tick, or with the game's own inputs, end, tick listener and setup ticks.
 * <p>
 * The pause has two modes ({@link PauseMode}): a viewer pause that runs no tick, or a pause that keeps running ticks held paused
 * ({@link org.fogofwarlabs.sc4j.engine.game.tick.GameClock#holdTick()}): the inputs still hand over their commands, so inputs that act while
 * paused (a viewer's controls that come back through the game's own command stream) still run, and only the phases that run while paused
 * run. Paused ticks count as ticks, so that mode suits inputs that follow the game time or their own stream rather than tick numbers, with an
 * end their inputs decide.
 * <p>
 * A seek runs at once ({@link #seek}) or over several updates ({@link #requestSeek}): a requested seek restores its snapshot or restarts its
 * game at once, then each {@link #update} runs its ticks for at most the seek budget ({@link #setSeekBudget}), at least one tick, and the next
 * update goes on from there, so that a client draws its frames while a long seek runs. The playback runs no tick of its own while a requested
 * seek runs. A seek does not present the ticks it runs on its way to its target: it switches the simulation's effect journal off for them
 * ({@link TickEffects#setPresenting}), so their effects neither play nor wait for the next play step, and switches it back as it was after
 * them, so the ticks after the target play their effects again. A restart presents nothing either: the player gives the new simulation's
 * journal the switch of the previous one and drops the effects queued in it by the time the listeners heard the restart, those of the new
 * game's setup ticks included ({@link TickEffects#dropQueued}).
 * <p>
 * A headless run calls {@link #runTick} until {@link #isFinished()}; a client calls {@link #update} with the time between two frames. An update
 * checks before each tick that the playback is still in the state it started in (paused or not, no requested seek), so a playback paused,
 * resumed or sent seeking between two ticks stops the update; a host that has a budget of its own for the ticks of a frame passes a gate the
 * update asks before each tick ({@link #update(long, BooleanSupplier)}). The player is not thread-safe; it runs on the game's thread.
 * <p>
 * The player owns its start ({@link ReplayStart}): a restart closes the start it replaces once the listeners heard the restart, and
 * {@link #close()} closes the last one, so that the game of a start releases what it holds outside the simulation. The owner closes the
 * player when the playback ends and runs it no more.
 */
public final class ReplayPlayer implements SimulationDriver, AutoCloseable {
    /**
     * The ticks between two snapshots of a player created without its own interval.
     */
    public static final int DEFAULT_SNAPSHOT_INTERVAL = 1000;
    /**
     * The snapshot interval of a forward-only player: it takes no snapshot and restarts no game, runs the simulation directly, records every
     * tick and seeks forward only, whatever the game can do.
     */
    public static final int FORWARD_ONLY = 0;
    /**
     * The most bytes of captured values the snapshots of a player's timeline hold (256 MiB) unless its owner sets another limit
     * ({@link Timeline#setSnapshotByteLimit}); past it, the timeline thins the older snapshots.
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
         * Ticks keep running at the pace of the playback while paused, each held paused: the inputs hand over their commands, then only the
         * phases that run while paused run.
         */
        PAUSED_TICKS
    }

    /**
     * Says what a seek back does with the ticks the playback ran held paused ({@link PauseMode#PAUSED_TICKS}).
     */
    public enum SeekBackMode {
        /**
         * A seek back takes the course of the playback again: a tick that ran held paused runs held again, so that the game reaches every tick
         * of the course in the state the playback had there. A game that can snapshot restores the nearest snapshot at or before the target and
         * keeps the course after it; a game that cannot restarts on a new game that runs the course up to the target and goes on along it.
         */
        REPEAT_HELD_TICKS,
        /**
         * A seek back drops the ticks the playback ran held paused: the game runs only the replay's own ticks from the replay's start up to
         * the target, as a playback that never paused, and goes on from there with new ticks. A game that cannot snapshot restarts on a new game
         * that runs no held tick; a game that can snapshot restores the nearest snapshot at or before the target, or at or before the course's
         * first held tick if that comes earlier, drops the course after the restored tick and runs the ticks from there. The target then
         * counts the replay's own ticks only. Suits inputs that follow their own stream, whose held ticks hand over controls the replay's
         * course does not take again.
         */
        DROP_HELD_TICKS
    }

    /**
     * Hears what a seek does to the playback: the restart of a game that cannot snapshot and the ticks the seek runs.
     */
    public interface Listener {
        /**
         * Called when a seek back restarted the playback on a new game at the replay's start ({@link ReplayStart.Factory}), before the seek
         * runs the new game's ticks: the player's simulation ({@link ReplayPlayer#getSimulation()}) now runs the new game, and whatever shows or
         * reads the previous game moves to the new one, for example a host's own runtime around the game, which its factory created with the
         * new start. The effect journal of the new simulation presents as the previous one did ({@link TickEffects#isPresenting}); the effects
         * queued in it when the listeners heard the restart, those of the new game's setup ticks and those a listener submits here, are dropped
         * unplayed, as the seek presents nothing on its way to its target. The player closes the previous start once every listener heard the
         * restart ({@link ReplayStart#close()}). The default does nothing.
         *
         * @param player       the player
         * @param previousGame the game the playback ran before
         */
        default void onRestarted(@NotNull ReplayPlayer player, @NotNull Game previousGame) {
        }

        /**
         * Called after each tick a seek runs on its way to the target: the playback reached {@link ReplayPlayer#getTick()} of the ticks from
         * the first tick of the seek's run up to the target. The default does nothing.
         *
         * @param player     the player
         * @param firstTick  the tick the seek's run started at: the playback's tick, the tick a seek back restored, or the replay's start tick
         *                   after a restart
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
         * Hands over the commands of the replay's inputs at the tick.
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
     * Creates a {@link ReplayPlayer} instance at the game's tick over a simulation created without inputs, before its first regular tick
     * (after the game's setup ticks): the player binds the simulation's inputs. A game that cannot snapshot plays forward only, as a
     * forward-only player does.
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
     * Creates a {@link ReplayPlayer} instance at the replay's start of a game the factory creates: the player binds the inputs of the start's
     * simulation. A seeking player of a game that cannot snapshot seeks back by a restart on a new start of the factory; a forward-only player
     * creates one start only.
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
     * @return the simulation of the replayed game, which the player runs; a restart replaces it by the simulation of a new game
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
     * @return {@code true} if a seek may go back (through a timeline or a restart through the factory of the starts), {@code false} otherwise
     */
    public boolean canSeekBack() {
        return this.timeline != null || this.starts != null;
    }

    /**
     * @return the pacer of the playback: its speed and its current tick rate, at first the game's at the replay's start; once it follows the game's clock ({@link SimulationPacer#setGameClock}) a restart moves it to the new game's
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
     * @return the state hash checkpoints of the recording the playback did not reach so far: those of the replay's inputs when they compare
     *         checkpoints ({@link PlaybackInputs#getMismatchCount()}), {@code 0} otherwise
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
     * Sets whether the playback is paused: while paused, {@link #update} runs no tick or ticks held paused, as the {@link PauseMode} says.
     *
     * @param paused whether the playback pauses
     */
    public void setPaused(boolean paused) {
        this.paused = paused;
    }

    /**
     * @return the ticks between two snapshots of the timeline, {@code 0} without timeline (a forward-only player or a game that cannot snapshot)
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
     * @return the tick the replay ends at, the first tick the player does not run, or {@link ReplayEnd#UNKNOWN_TICK} if the inputs decide the
     *         end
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
     * @return {@code true} if the playback reached the replay's end, so that no further tick of the playback runs, {@code false} otherwise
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
     * Sets what the next seeks back do with the ticks the playback ran held paused: run them held again, or drop them so that the game runs
     * only the replay's own ticks. A seek back that ran keeps its course.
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
     * Sets the most time one update spends on the ticks of a requested seek ({@link #requestSeek}): an update runs one tick of the seek, then
     * more while the time it spent stays below the budget.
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
     * @return {@code true} if a requested seek runs, which the updates go on with until the playback reaches its target or the replay's end,
     *         {@code false} otherwise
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
     * Adds a listener of the seeks: the restarts and the ticks a seek runs. Called in the order they were added.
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
     * Runs the next tick of the playback: after a seek back a tick of the course again, of the timeline or, on a restarted game, a tick the
     * first game ran, held paused again if it ran so, unless the seek back dropped the held ticks with the course after them
     * ({@link SeekBackMode#DROP_HELD_TICKS}); otherwise the next tick of the replay.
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
     * Runs the next tick of the playback held paused ({@link PauseMode#PAUSED_TICKS}): the inputs hand over their commands, then only the
     * phases that run while paused run. After a seek back the ticks after the playback's tick are dropped first, so that the playback goes on
     * from there.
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
     * Plays the ticks that some elapsed time allows at the playback speed through the pacer. A paused playback runs no tick, or ticks held
     * paused at the same pace ({@link PauseMode#PAUSED_TICKS}). While a requested seek runs ({@link #requestSeek}), the update runs the seek's
     * ticks for at most the seek budget instead, paused or not, and the pacer gathers no time. Before each tick the update checks that the
     * playback is still paused or running as it was when the update started and that no seek was requested since; otherwise it stops, and the
     * next update goes on in the new state.
     *
     * @param elapsedMilliseconds the time since the last update in milliseconds
     * @return the ticks that ran
     * @throws UncheckedIOException if a snapshot does not restore; a requested seek then ends
     */
    public int update(long elapsedMilliseconds) {
        return this.update(elapsedMilliseconds, OPEN_GATE);
    }

    /**
     * Plays the ticks that some elapsed time allows as {@link #update(long)} does, and asks a gate of the host before each tick: the update stops
     * at the first tick the gate refuses, for example when the host's time budget for the frame ran out, and the pacer keeps the time of that
     * tick as of a tick that could not run. The gate may also pause or resume the playback, or request a seek; the update then stops before the
     * tick, as for a change between two ticks. A host that runs the paused ticks of a playback ({@link PauseMode#PAUSED_TICKS}) through its
     * updates thus stops them when its viewer resumes the playback or its budget runs out.
     *
     * @param elapsedMilliseconds the time since the last update in milliseconds
     * @param tickGate            asked before each tick of the update, the ticks of a requested seek included: {@code true} if the tick may
     *                            run, {@code false} if the update stops
     * @return the ticks that ran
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
     * Brings the game to a tick of the replay at once: forward by running the ticks up to it or the replay's end, back by restoring the nearest
     * earlier snapshot, or for a game that cannot snapshot by a restart on a new game at the replay's start, and running the ticks from there; the
     * ticks that ran held paused run held again or are dropped, as the seek-back mode says ({@link #setSeekBackMode}). A seek to a failed tick or an
     * earlier one ends the failure, unless the playback runs forward only. The listeners hear a restart and every tick the seek runs; the
     * simulation's effect journal presents neither the restart nor those ticks. The pacer keeps its speed and the playback its pause. A requested
     * seek that still runs ends.
     *
     * @param tick the tick, limited to the replay's start tick and to its end tick if known
     * @throws IOException                   if a snapshot does not restore or the restored game does not reach its state hash, the game is then
     *                                       in a partly restored state; or if the replay's start does not fit the new game of a restart or that
     *                                       game starts at another tick than the replay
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
     * Starts a seek that the updates run ({@link #update}): restores the nearest snapshot at or before the target at once, or for a game that cannot
     * snapshot restarts it on a new game at the replay's start, and leaves the ticks up to the target to the updates, each running them for at most
     * the seek budget ({@link #setSeekBudget}). A seek back runs the ticks that ran held paused held again or drops them, as the seek-back mode says
     * ({@link #setSeekBackMode}). A seek to a failed tick or an earlier one ends the failure, unless the playback runs forward only. The seek ends
     * when the playback reaches the target or the replay's end, or at {@link #cancelSeek}; a new seek replaces it. The listeners hear a restart and
     * every tick the seek runs; the simulation's effect journal presents neither the restart nor those ticks.
     *
     * @param tick the tick, limited to the replay's start tick and to its end tick if known
     * @throws IOException                   if a snapshot does not restore or the restored game does not reach its state hash, the game is then
     *                                       in a partly restored state; or if the replay's start does not fit the new game of a restart or that
     *                                       game starts at another tick than the replay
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
     * Ends a requested seek where it is: the playback goes on from the tick the seek reached. Without a requested seek nothing changes.
     */
    public void cancelSeek() {
        this.seekTarget = NO_SEEK_TARGET;
    }

    /**
     * Brings a game that can snapshot back to a tick before the playback's tick: restores the nearest snapshot at or before it and keeps the
     * course after it, which the playback runs again. A seek back that drops the held ticks ({@link SeekBackMode#DROP_HELD_TICKS}) of a course
     * that ran some restores the nearest snapshot at or before the first held tick instead if that comes earlier, and drops the course after
     * the restored tick.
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
     * Restarts the playback of a game that cannot snapshot on a new game at the replay's start: binds the new start's simulation to the player's
     * inputs, gives its effect journal the switch of the previous one, moves the pacer that follows the previous game's clock to the new game's
     * ({@link SimulationPacer#setGameClock}), forgets the course of the previous game if the seek back drops the held ticks
     * ({@link SeekBackMode#DROP_HELD_TICKS}), lets the listeners hear the restart, closes the previous start and then drops the effects queued
     * in the new journal. A new start the player rejects is closed, and the playback stays on the previous one.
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
     * Closes the playback's current start ({@link ReplayStart#close()}), so that its game releases what it holds outside the simulation. The
     * owner runs the player no more afterwards; a second close does nothing.
     */
    @Override
    public void close() {
        if (this.closed) {
            return;
        }

        this.closed = true;

        this.start.close();
    }

    /**
     * Runs one tick of a paced update of the running playback: asks the update's gate, then runs the tick if the playback still runs and no seek
     * was requested.
     */
    private boolean runUpdateTick() {
        return this.tickGate.getAsBoolean() && !this.paused && this.seekTarget == NO_SEEK_TARGET && this.runTick();
    }

    /**
     * Runs one tick held paused of a paced update of the paused playback: asks the update's gate, then runs the tick if the playback is still
     * paused and no seek was requested.
     */
    private boolean runUpdatePausedTick() {
        return this.tickGate.getAsBoolean() && this.paused && this.seekTarget == NO_SEEK_TARGET && this.runPausedTick();
    }

    /**
     * Runs the ticks of the requested seek: one, then more while the time spent stays below the budget, each once the tick gate lets it run, until
     * the playback reaches the target or the replay's end, which ends the seek, as a failed restore does. A listener that requests another seek
     * or cancels this one stops the run. The simulation's effect journal presents none of the ticks and presents as before after them; after a
     * restart that a listener's seek made, the journal of the new simulation does.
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
     * Forgets which ticks from a tick on ran held paused, for a course that the playback dropped from that tick on.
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
     * Runs a new tick at the present with its inputs, through the timeline or, forward only, the simulation, which records it, and confirms its
     * effects. The tick is noted held or not, for a seek back that drops the held ticks and for a restarted game that runs the tick again.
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
}
