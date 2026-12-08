package org.fogofwarlabs.sc4j.engine.simulation;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.state.snapshot.LocalActionJournal;
import org.fogofwarlabs.sc4j.engine.state.snapshot.MachineInputRecord;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotSubject;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.LongSupplier;

/**
 * Runs the ticks of one game: the one driver of every game, local, headless, network or replay. The simulation is bound to its game when it
 * is created, and to its {@link TickInputs} either then or, for a game whose input source exists only after its setup ticks, once before
 * its first regular tick ({@link #setInputs}); the same simulation runs the setup ticks ({@link #setupTick}) and then the regular ticks.
 * Each {@link #tick} prepares the tick's local state ({@link #prepareTick}), prepares the inputs, takes the periodic state hash of its
 * {@link HashSchedule}, runs the game's tick skeleton ({@link org.fogofwarlabs.sc4j.engine.game.tick.TickRunner}) with the inputs' commands at
 * the command point, then tells its {@link TickListener}s and ends the tick in its {@link TickEffects} journal. Each {@link #setupTick} tells
 * the listeners too; the effects of a setup tick are final and play at the journal's next play step. Network sessions, rollback timelines and
 * replay players are drivers on top of it: they run its ticks and supply its inputs.
 * <p>
 * The simulation also drives the game's per-machine state across restores: the per-tick machine inputs ({@link Game#getMachineInputs()}),
 * which every run again of a tick reads as its first run read them, the client's local actions ({@link Game#getLocalActions()}), which a
 * restore that undid them applies again before their tick, and the effect journal. It keeps the frontier for them, the first tick that did not
 * run since the last drop of the course ({@link #getFrontierTick()}): a run of a tick below it is a run again ({@link #isRerun()}). A restore
 * keeps the live machine inputs for the next first run, a driver that hands the game back to the client after it ran ticks again applies them
 * ({@link #applyLiveInputs}), a confirm drops what no restore reaches any more ({@link #confirm}), and a driver that goes on along a new
 * course after a restore drops the old one ({@link #dropCourse}).
 * <p>
 * A recorder ({@link #setRecorder}) hears each tick once, at its command point: the tick with its shared hash on demand
 * ({@link #computeSharedTickHash()}), then a copy of every command before it executes. A driver whose ticks may run again with other commands
 * runs them with {@link #tickUnrecorded} and records each tick once its commands are final ({@link #recordTick}). The commands of the game's
 * session that the game does not run, such as chat lines, reach the recorder through {@link #recordSessionCommand}.
 * <p>
 * The hash of tick {@code n} ({@link #computeTickHash()}) is the game's state hash between ticks, before tick {@code n}'s commands, with the
 * clock at tick {@code n}: the one hash point of the lockstep exchange, rollback, replay checkpoints and state snapshots. The exchange and the
 * replay checkpoints take the shared hash at that point ({@link #computeSharedTickHash()}), which leaves out the parts of the game that the tick
 * code writes by the machine it runs on; the periodic hashes and the snapshots take the full one.
 * <p>
 * Determinism contract: the commands of a tick come only from the inputs and run at the command point in submission order; listeners and
 * recorders write nothing the state hash or the state snapshot covers and issue no command ({@link TickListener}). The simulation is not
 * thread-safe; it runs on the game's thread.
 */
public final class Simulation {
    /**
     * Executes the commands it receives, after the recorder of a recorded tick got a copy.
     */
    private final class ExecutingSink implements CommandSink {
        /**
         * Submits one command of a player: hands a copy to the recorder while the tick is recorded and executes it now.
         *
         * @param <C>     the command class
         * @param player  the issuing player
         * @param type    the command type
         * @param command the command
         */
        @Override
        public <C> void submit(@NotNull Player player, @NotNull CommandType<C> type, @NotNull C command) {
            Simulation simulation = Simulation.this;
            TickRecorder target = simulation.recording ? simulation.recorder : null;

            if (target != null) {
                target.submit(player, type, command);
            }

            type.execute(simulation.game, player, command);
        }
    }

    private final @NotNull Game game;
    private @NotNull TickInputs inputs;
    private boolean inputsBound;

    private final @NotNull TickEffects effects;
    private final @NotNull List<@NotNull TickListener> listeners;

    private final @NotNull ExecutingSink sink;
    private final @NotNull Runnable commandPoint;
    private final @NotNull LongSupplier tickHash;

    private @Nullable TickRecorder recorder;
    private @NotNull HashSchedule hashSchedule;
    private @Nullable TickHashListener hashListener;

    private int runningTick;
    private boolean recording;
    private boolean started;
    private boolean prepared;

    private int frontierTick;
    private boolean rerun;

    /**
     * Creates a {@link Simulation} instance of a game without commands, whose inputs may be set once before its first regular tick
     * ({@link #setInputs}).
     *
     * @param game the game
     */
    public Simulation(@NotNull Game game) {
        this(game, TickInputs.NONE, false);
    }

    /**
     * Creates a {@link Simulation} instance bound to its inputs.
     *
     * @param game   the game
     * @param inputs the inputs of every tick
     */
    public Simulation(@NotNull Game game, @NotNull TickInputs inputs) {
        this(game, inputs, true);
    }

    private Simulation(@NotNull Game game, @NotNull TickInputs inputs, boolean inputsBound) {
        this.game        = game;
        this.inputs      = inputs;
        this.inputsBound = inputsBound;

        this.effects   = new TickEffects();
        this.listeners = new ArrayList<>();

        this.sink         = new ExecutingSink();
        this.commandPoint = this::applyInputs;
        this.tickHash     = this::computeSharedTickHash;

        this.recorder     = null;
        this.hashSchedule = HashSchedule.NONE;
        this.hashListener = null;

        this.runningTick = 0;
        this.recording   = false;
        this.started     = false;
        this.prepared    = false;

        this.frontierTick = 0;
        this.rerun        = false;
    }

    /**
     * @return the game
     */
    public @NotNull Game getGame() {
        return this.game;
    }

    /**
     * @return the inputs of every tick, {@link TickInputs#NONE} while a simulation created without inputs has none set
     */
    public @NotNull TickInputs getInputs() {
        return this.inputs;
    }

    /**
     * Sets the inputs of a simulation created without inputs, once, before its first regular tick: a game whose input source exists only
     * after its setup ticks runs them through this simulation, then sets the inputs.
     *
     * @param inputs the inputs of every tick
     * @throws IllegalStateException if the simulation is bound to its inputs already or ran a regular tick
     */
    public void setInputs(@NotNull TickInputs inputs) {
        if (this.inputsBound || this.started) {
            throw Exceptions.newIllegalStateException("The simulation takes its inputs once, before its first regular tick.");
        }

        this.inputs      = inputs;
        this.inputsBound = true;
    }

    /**
     * @return the tick that runs next: the game clock's tick
     */
    public int getTick() {
        return this.game.getClock().getTick();
    }

    /**
     * @return {@code true} if the simulation ran a regular tick, so that it runs no further setup tick and takes no inputs any more,
     *         {@code false} otherwise
     */
    public boolean isStarted() {
        return this.started;
    }

    /**
     * @return the frontier: the first tick that did not run since the last drop of the course ({@link #dropCourse}); the first run of a tick
     *         moves it past the tick
     */
    public int getFrontierTick() {
        return this.frontierTick;
    }

    /**
     * @return {@code true} if the tick prepared last runs again: it ran before since the last drop of the course, so that it is below the
     *         frontier ({@link #getFrontierTick()}), {@code false} for a first run
     */
    public boolean isRerun() {
        return this.rerun;
    }

    /**
     * @return {@code true} if a tick failed and no tick runs until a restore to the failed tick or an earlier one, {@code false} otherwise
     */
    public boolean isFailed() {
        return this.game.getTickRunner().isFailed();
    }

    /**
     * @return the journal of the effects of the ticks that may run again
     */
    public @NotNull TickEffects getEffects() {
        return this.effects;
    }

    /**
     * @return the recorder of the ticks, or {@code null} if none is set
     */
    public @Nullable TickRecorder getRecorder() {
        return this.recorder;
    }

    /**
     * Sets the recorder of the ticks: from the next recorded tick on it hears every tick and every command. A replay recorder is set before
     * the game's first tick.
     *
     * @param recorder the recorder, or {@code null} to record nothing
     */
    public void setRecorder(@Nullable TickRecorder recorder) {
        this.recorder = recorder;
    }

    /**
     * @return the schedule of the periodic state hashes
     */
    public @NotNull HashSchedule getHashSchedule() {
        return this.hashSchedule;
    }

    /**
     * Sets the periodic state hashes: before every run of a tick of the schedule, after the inputs prepared it, the listener hears the full
     * state hash of the tick ({@link #computeTickHash()}).
     *
     * @param listener the listener, or {@code null} to take no periodic hash
     * @param schedule the ticks whose hash the listener hears
     */
    public void setHashListener(@Nullable TickHashListener listener, @NotNull HashSchedule schedule) {
        this.hashListener = listener;
        this.hashSchedule = schedule;
    }

    /**
     * Adds a listener of the setup ticks, ticks and restores that run from now on; listeners hear them in the order they were added.
     *
     * @param listener the listener
     */
    public void addTickListener(@NotNull TickListener listener) {
        this.listeners.add(listener);
    }

    /**
     * Removes a listener of the setup ticks, ticks and restores.
     *
     * @param listener the listener; a listener that was not added changes nothing
     */
    public void removeTickListener(@NotNull TickListener listener) {
        this.listeners.remove(listener);
    }

    /**
     * Computes the full state hash of the tick that runs next: the game's state hash between ticks, before the tick's commands
     * ({@link Game#computeStateHash()}). At a tick's command point it gives the same value, as the game is unchanged since the end of the
     * previous tick.
     *
     * @return the state hash
     */
    public long computeTickHash() {
        return this.game.computeStateHash();
    }

    /**
     * Computes the shared state hash of the tick that runs next, at the same point as {@link #computeTickHash()}: the game's state hash without
     * the parts that the tick code writes by the machine it runs on ({@link Game#computeSharedStateHash()}), which network sessions exchange and
     * recorders record.
     *
     * @return the shared state hash
     */
    public long computeSharedTickHash() {
        return this.game.computeSharedStateHash();
    }

    /**
     * Prepares the per-machine state of the tick that runs next, once per run of the tick, before its inputs: a run of a tick below the
     * frontier is a run again ({@link #isRerun()}), and a first run moves the frontier past the tick. The per-tick machine inputs apply the kept
     * live values and record the tick's values at a first run, or apply the values of the first run at a run again ({@link MachineInputRecord}),
     * then the local action journal replays the actions a restore undid up to the tick and applies every later action only, until the tick
     * ends ({@link LocalActionJournal}). A driver whose inputs or snapshots read the game before the tick runs, such as a
     * {@link org.fogofwarlabs.sc4j.engine.timeline.Timeline}, calls it first; the run of the tick calls it if the driver did not. A second call
     * before the tick ran, and a call after a tick failed ({@link #isFailed()}), change nothing.
     */
    public void prepareTick() {
        if (this.prepared || this.isFailed()) {
            return;
        }

        Game current = this.game;
        int tick = current.getClock().getTick();
        int frontier = this.frontierTick;

        this.prepared = true;
        this.rerun    = tick < frontier;

        if (!this.rerun) {
            this.frontierTick = tick + 1;
        }

        current.getMachineInputs().prepare(tick, frontier);
        current.getLocalActions().prepare(tick);
    }

    /**
     * Runs the next tick and records it: prepares the tick's local state ({@link #prepareTick}) and the inputs, takes the periodic hash if the
     * schedule asks for it, runs the tick with the inputs' commands at its command point (the recorder hears the tick there), then tells the
     * listeners and ends the tick in the effect journal.
     *
     * @throws IllegalStateException if an earlier tick failed
     */
    public void tick() {
        this.runTick(true);
    }

    /**
     * Runs the next tick as {@link #tick} does, without recording it: for a driver whose ticks may run again with other commands, which records
     * each tick once its commands are final ({@link #recordTick}).
     *
     * @throws IllegalStateException if an earlier tick failed
     */
    public void tickUnrecorded() {
        this.runTick(false);
    }

    /**
     * Runs one setup tick: the setup phases inside an active random range, without inputs, tick number, game time or hash, for worlds that
     * settle before the first tick, then tells the listeners ({@link TickListener#onSetupTick}). The listeners submit the effects of the setup
     * tick to the effect journal with the tick {@link TickEffects#SETUP_TICK}; they play at the journal's next play step. The game runs its
     * setup ticks through the simulation that then runs its regular ticks.
     *
     * @throws IllegalStateException if an earlier tick failed or the simulation ran a regular tick
     */
    public void setupTick() {
        if (this.started) {
            throw Exceptions.newIllegalStateException("The simulation runs setup ticks only before its first regular tick.");
        }

        Game current = this.game;
        LocalActionJournal actions = current.getLocalActions();

        actions.setRunning(true);

        try {
            current.getTickRunner().runSetupTick();

            for (int index = 0; index < this.listeners.size(); index++) {
                this.listeners.get(index).onSetupTick(current);
            }
        } finally {
            actions.setRunning(false);
        }
    }

    /**
     * Records a tick that ran unrecorded once its commands are final: the recorder hears the tick with the hash of its last run and the commands
     * the inputs hand over, as at the tick's command point. Each tick is recorded once, in tick order.
     *
     * @param tick     the tick
     * @param tickHash supplies the shared state hash of the tick's last run ({@link #computeSharedTickHash()})
     * @param inputs   the final inputs of the tick, which hand over its commands again without reading the game
     */
    public void recordTick(int tick, @NotNull LongSupplier tickHash, @NotNull TickInputs inputs) {
        TickRecorder target = this.recorder;

        if (target == null) {
            return;
        }

        target.recordTick(tick, tickHash);
        inputs.submitInputs(this.game, tick, target);
    }

    /**
     * Hands a command of the game's session that the game does not run, such as a chat line or a member's departure, to the recorder with the
     * tick that runs next ({@link TickRecorder#recordSessionCommand}): a replay keeps it beside the ticks' commands. The game does not run it;
     * without a recorder nothing happens.
     *
     * @param <C>     the command class
     * @param player  the player of the member the command comes from, or {@code null} for a member that plays none or the session itself
     * @param type    the command type, whose codec encodes the command
     * @param command the command
     */
    public <C> void recordSessionCommand(@Nullable Player player, @NotNull CommandType<C> type, @NotNull C command) {
        TickRecorder target = this.recorder;

        if (target != null) {
            target.recordSessionCommand(this.getTick(), player, type, command);
        }
    }

    /**
     * Restores the game from a snapshot captured between ticks: the per-tick machine inputs keep the live values for the next first run, the game
     * reads the shared state and the local section and its systems rebuild the rest of their local state
     * ({@link StateSnapshotBuffer#restore(SnapshotSubject, boolean)}), the effects of the ticks from the snapshot's tick on run again, and the
     * listeners hear the restore. The local actions from the restored position on are applied again before the runs of their ticks. A failure
     * of the snapshot's tick or of a later one ends ({@link #isFailed()}), so that the game runs its ticks again from there; the same inputs
     * fail the same tick again.
     *
     * @param snapshot the snapshot
     * @param checked  {@code true} to check the restored state against the snapshot's state hash, {@code false} to compute none
     * @throws IOException           if the snapshot does not fit the game, or a checked restore does not reach the snapshot's state hash
     * @throws IllegalStateException if a checked restore's snapshot has no state hash, or bringing the local state in line changed the state hash of a checked restore
     */
    public void restore(@NotNull StateSnapshotBuffer snapshot, boolean checked) throws IOException {
        Game current = this.game;

        this.prepared = false;

        current.getLocalActions().setRunning(false);
        current.getMachineInputs().onRestore();
        snapshot.restore(current, checked);

        int tick = current.getClock().getTick();

        this.effects.rollback(tick);

        for (int index = 0; index < this.listeners.size(); index++) {
            this.listeners.get(index).onRestore(this.game, tick);
        }
    }

    /**
     * Confirms the ticks below a count: no restore reaches them any more, so the effect journal forgets their effects and queues their
     * confirmed-only effects, the per-tick machine inputs drop their frames and the local action journal drops their applied actions. A driver
     * that never restores confirms each tick after it ran.
     *
     * @param ticks the ticks confirmed so far; a count lower than the current one changes nothing
     */
    public void confirm(int ticks) {
        Game current = this.game;

        this.effects.confirm(ticks);
        current.getMachineInputs().confirm(ticks);
        current.getLocalActions().confirm(ticks);
    }

    /**
     * Confirms the effects of the ticks below a count only ({@link TickEffects}): the effect journal forgets them and queues their
     * confirmed-only effects, while the per-tick machine inputs and the local actions stay for a restore. A driver whose restores still reach
     * the ticks it presented, such as a replay player that seeks back, confirms the effects of each tick it reached.
     *
     * @param ticks the ticks whose effects are confirmed; a count lower than the current one changes nothing
     */
    public void confirmEffects(int ticks) {
        this.effects.confirm(ticks);
    }

    /**
     * Applies the live machine inputs that a restore kept when a driver hands the game back to the client after it ran ticks again, in the middle
     * of a re-simulation or at its end: the client reads and writes the live values until the next run, and the next run or restore keeps the
     * values the client wrote as the live values of the next first run ({@link MachineInputRecord#applyLiveValues()}). A
     * {@link org.fogofwarlabs.sc4j.engine.timeline.Timeline} calls it at the end of every re-simulation and rewind. Does nothing unless a
     * restore kept the live values and no first run took them yet, or while a tick is prepared.
     */
    public void applyLiveInputs() {
        if (this.prepared) {
            return;
        }

        this.game.getMachineInputs().applyLiveValues();
    }

    /**
     * Drops the course after the game's tick, along which the game goes on no more: the frontier moves back to the tick, so that the tick's
     * next run is a first run, the per-tick machine inputs drop the frames from the tick on, the local action journal drops the actions that a
     * restore made pending, and the effects with a match window that wait to be taken over vanish. A driver calls it after a restore when the game goes on along a new course, such as
     * a timeline that drops its ticks after a rewind ({@link org.fogofwarlabs.sc4j.engine.timeline.Timeline#truncate}).
     */
    public void dropCourse() {
        Game current = this.game;
        int tick = current.getClock().getTick();

        this.frontierTick = Math.min(this.frontierTick, tick);

        current.getMachineInputs().dropCourse(tick);
        current.getLocalActions().dropCourse();
        this.effects.dropCourse();
    }

    private void runTick(boolean record) {
        Game current = this.game;
        int tick = current.getClock().getTick();
        TickHashListener listener = this.hashListener;

        this.prepareTick();

        try {
            this.inputs.prepare(current, tick);

            if (listener != null && this.hashSchedule.isHashTick(tick)) {
                listener.onTickHash(tick, current.computeStateHash());
            }

            this.runningTick = tick;
            this.recording   = record && this.recorder != null;
            this.started     = true;

            current.getTickRunner().runTick(this.commandPoint);

            this.recording = false;

            for (int index = 0; index < this.listeners.size(); index++) {
                this.listeners.get(index).onTick(current, tick);
            }

            this.effects.endTick(tick, this.frontierTick);
        } finally {
            this.recording = false;
            this.prepared  = false;

            current.getLocalActions().setRunning(false);
        }
    }

    /**
     * Applies the inputs of the running tick at its command point: the recorder of a recorded tick hears the tick first.
     */
    private void applyInputs() {
        TickRecorder target = this.recording ? this.recorder : null;

        if (target != null) {
            target.recordTick(this.runningTick, this.tickHash);
        }

        this.inputs.submitInputs(this.game, this.runningTick, this.sink);
    }
}
