package org.fogofwarlabs.sc4j.engine.simulation;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.work.NoWaitSection;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.tick.TickRunner;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.state.StateHashBreakdown;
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
 * Runs the ticks of one game with the commands of its {@link TickInputs}. The inputs are set at creation or once before the first regular
 * tick ({@link #setInputs}). Each {@link #tick} prepares the tick ({@link #prepareTick}) and the inputs, takes the periodic state hash of the
 * {@link HashSchedule}, runs the game's {@link TickRunner} with the inputs' commands at the command
 * point, tells the {@link TickListener}s and ends the tick in the {@link TickEffects} journal. {@link #setupTick} runs a setup tick before the
 * first regular tick.
 * <p>
 * The simulation keeps the per-machine state across restores: the per-tick machine inputs ({@link Game#getMachineInputs()}), the local
 * actions ({@link Game#getLocalActions()}) and the effect journal. A run of a tick below the frontier ({@link #getFrontierTick()}) is a run
 * again ({@link #isRerun()}). {@link #confirm} drops what no restore reaches; {@link #dropCourse} drops the ticks after a restore.
 * <p>
 * A recorder ({@link #setRecorder}) receives each tick once at its command point, then a copy of every command before it executes.
 * {@link #tickUnrecorded} runs a tick without recording; {@link #recordTick} records it later.
 * <p>
 * The hash of tick {@code n} ({@link #computeTickHash()}) is the game's state hash before tick {@code n}'s commands, with the clock at tick
 * {@code n}. {@link #computeSharedTickHash()} takes the shared hash at the same point; a prepared tick takes it once and keeps it until its
 * commands run.
 * <p>
 * A tick, its preparation and a setup tick run in a {@link NoWaitSection}: code in them that would wait for the user's answer, such as the first
 * use of a file outside the mod folder, is refused at once.
 * <p>
 * Determinism contract: the commands of a tick come only from the inputs and run at the command point in submission order. The simulation is
 * not thread-safe.
 */
public final class Simulation {
    private static final int NO_HASHED_TICK = -1;

    /**
     * Executes the commands it receives and copies them to the recorder of a recorded tick.
     */
    private final class ExecutingSink implements CommandSink {
        /**
         * Submits one command of a player.
         * <p>
         * Copies the command to the recorder of a recorded tick and executes it.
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

            simulation.closeTickHash();

            type.execute(simulation.game, player, command);
        }
    }

    private final @NotNull Game game;
    private @NotNull TickInputs inputs;
    private boolean inputsBound;

    private final @NotNull TickEffects effects;
    private final @NotNull List<@NotNull TickListener> listeners;
    private final @NotNull List<@NotNull StatePart> stateParts;

    private final @NotNull ExecutingSink sink;
    private final @NotNull Runnable commandPoint;
    private final @NotNull LongSupplier tickHash;

    private @Nullable TickRecorder recorder;
    private @NotNull HashSchedule hashSchedule;
    private @Nullable HashPointListener hashPointListener;

    private boolean tickHashOpen;
    private int hashedTick;
    private long sharedTickHash;

    private int runningTick;
    private boolean recording;
    private boolean started;
    private boolean prepared;

    private int frontierTick;
    private boolean rerun;

    /**
     * Creates a {@link Simulation} instance without inputs. The inputs may be set once before the first regular tick ({@link #setInputs}).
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

        this.effects    = new TickEffects();
        this.listeners  = new ArrayList<>();
        this.stateParts = new ArrayList<>();

        this.sink         = new ExecutingSink();
        this.commandPoint = this::applyInputs;
        this.tickHash     = this::computeSharedTickHash;

        this.recorder          = null;
        this.hashSchedule      = HashSchedule.NONE;
        this.hashPointListener = null;

        this.tickHashOpen   = false;
        this.hashedTick     = NO_HASHED_TICK;
        this.sharedTickHash = 0L;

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
     * @return the inputs of every tick, {@link TickInputs#NONE} if none are set
     */
    public @NotNull TickInputs getInputs() {
        return this.inputs;
    }

    /**
     * Sets the inputs of a simulation created without inputs, once, before its first regular tick.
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
     * @return {@code true} if the simulation ran a regular tick, {@code false} otherwise
     */
    public boolean isStarted() {
        return this.started;
    }

    /**
     * @return the first tick that did not run since the last drop of the course ({@link #dropCourse})
     */
    public int getFrontierTick() {
        return this.frontierTick;
    }

    /**
     * @return {@code true} if the tick prepared last is below the frontier ({@link #getFrontierTick()}), {@code false} otherwise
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
    public @Nullable TickRecorder findRecorder() {
        return this.recorder;
    }

    /**
     * Sets the recorder of the ticks. It receives every recorded tick from the next one on.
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
     * Sets the listener of the periodic state hashes. Before every run of a scheduled tick, after the inputs are prepared, the listener
     * receives the tick's state hash ({@link #computeTickHash()}). Replaces the listener of the periodic hash points ({@link #setHashPointListener}).
     *
     * @param listener the listener, or {@code null} to take no periodic hash
     * @param schedule the ticks whose hash the listener hears
     */
    public void setHashListener(@Nullable TickHashListener listener, @NotNull HashSchedule schedule) {
        this.setHashPointListener(listener == null ? null : tick -> listener.onTickHash(tick, this.computeTickHash()), schedule);
    }

    /**
     * Sets the listener of the periodic hash points, which takes the hashes it needs itself. Before every run of a scheduled tick, after the
     * inputs are prepared, the listener hears the tick. Replaces the listener of the periodic state hashes ({@link #setHashListener}).
     *
     * @param listener the listener, or {@code null} to hear no hash point
     * @param schedule the ticks whose hash point the listener hears
     */
    public void setHashPointListener(@Nullable HashPointListener listener, @NotNull HashSchedule schedule) {
        this.hashPointListener = listener;
        this.hashSchedule      = schedule;
    }

    /**
     * Adds a listener of the setup ticks, ticks and restores. Listeners are called in the order they are added.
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
     * Adds a part beside the game that every later {@link SimulationState} includes. The parts are restored in the order they are added.
     *
     * @param part the part
     */
    public void addStatePart(@NotNull StatePart part) {
        this.stateParts.add(part);
    }

    /**
     * Removes a part beside the game. The states that were saved before keep its values.
     *
     * @param part the part; a part that was not added changes nothing
     */
    public void removeStatePart(@NotNull StatePart part) {
        this.stateParts.remove(part);
    }

    /**
     * Computes the state hash of the tick that runs next, before the tick's commands ({@link Game#computeStateHash()}).
     *
     * @return the state hash
     */
    public long computeTickHash() {
        return this.game.computeStateHash();
    }

    /**
     * Computes the shared state hash of the tick that runs next, before the tick's commands ({@link Game#computeSharedStateHash()}). A prepared
     * tick ({@link #prepareTick}) keeps the hash it takes first, up to its command point, and returns it again until its first command runs,
     * its command point ends or a restore.
     *
     * @return the shared state hash
     */
    public long computeSharedTickHash() {
        int tick = this.getTick();

        if (this.hashedTick == tick) {
            return this.sharedTickHash;
        }

        long hash = this.game.computeSharedStateHash();

        if (this.tickHashOpen) {
            this.hashedTick     = tick;
            this.sharedTickHash = hash;
        }

        return hash;
    }

    /**
     * Computes the shared state hash of the tick that runs next with the hash of each of its parts, before the tick's commands
     * ({@link Game#computeSharedStateHashBreakdown()}). Its state hash is the tick's shared state hash ({@link #computeSharedTickHash()}).
     *
     * @return the created breakdown of the current state
     */
    public @NotNull StateHashBreakdown computeSharedTickHashBreakdown() {
        return this.game.computeSharedStateHashBreakdown(this.computeSharedTickHash());
    }

    /**
     * Prepares the per-machine state of the tick that runs next, before its inputs. A first run moves the frontier past the tick. The per-tick
     * machine inputs ({@link MachineInputRecord}) and the local action journal ({@link LocalActionJournal}) prepare the tick. The run of the
     * tick calls this method if the driver did not. Does nothing if the tick is prepared already or a tick failed ({@link #isFailed()}).
     */
    public void prepareTick() {
        if (this.prepared || this.isFailed()) {
            return;
        }

        Game current = this.game;
        int tick = current.getClock().getTick();
        int frontier = this.frontierTick;

        this.prepared     = true;
        this.rerun        = tick < frontier;
        this.tickHashOpen = true;
        this.hashedTick   = NO_HASHED_TICK;

        if (!this.rerun) {
            this.frontierTick = tick + 1;
        }

        try (var ignored = NoWaitSection.enter()) {
            current.getMachineInputs().prepare(tick, frontier);
            current.getLocalActions().prepare(tick);
        }
    }

    /**
     * Runs the next tick and records it.
     *
     * @throws IllegalStateException if an earlier tick failed
     */
    public void tick() {
        this.runTick(true);
    }

    /**
     * Runs the next tick as {@link #tick} does, without recording it ({@link #recordTick}).
     *
     * @throws IllegalStateException if an earlier tick failed
     */
    public void tickUnrecorded() {
        this.runTick(false);
    }

    /**
     * Runs one setup tick: the setup phases inside an active random range, without inputs, tick number, game time or hash. Then calls the
     * listeners ({@link TickListener#onSetupTick}).
     *
     * @throws IllegalStateException if an earlier tick failed or the simulation ran a regular tick
     */
    public void setupTick() {
        if (this.started) {
            throw Exceptions.newIllegalStateException("The simulation runs setup ticks only before its first regular tick.");
        }

        Game current = this.game;
        LocalActionJournal actions = current.getLocalActions();

        this.closeTickHash();
        actions.setRunning(true);

        try (var ignored = NoWaitSection.enter()) {
            current.getTickRunner().runSetupTick();

            for (int index = 0; index < this.listeners.size(); index++) {
                this.listeners.get(index).onSetupTick(current);
            }
        } finally {
            actions.setRunning(false);
        }
    }

    /**
     * Records a tick that ran unrecorded: the recorder receives the tick with the hash of its last run and the commands of the inputs. Each
     * tick is recorded once, in tick order. Does nothing without a recorder.
     *
     * @param tick     the tick
     * @param tickHash supplies the shared state hash of the tick's last run ({@link #computeSharedTickHash()})
     * @param inputs   the final inputs of the tick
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
     * Hands a session command that the game does not run, such as a chat line, to the recorder with the tick that runs next
     * ({@link TickRecorder#recordSessionCommand}). Does nothing without a recorder.
     *
     * @param <C>     the command class
     * @param player  the player of the participant the command comes from, or {@code null} for an observer or the session itself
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
     * Restores the game from a snapshot captured between ticks ({@link StateSnapshotBuffer#restore(SnapshotSubject, boolean)}) and calls the
     * listeners. The per-tick machine inputs keep the live values for the next first run, and the effect journal marks the ticks from the
     * snapshot's tick on. A failure of the snapshot's tick or a later one is cleared ({@link #isFailed()}).
     *
     * @param snapshot the snapshot
     * @param checked  {@code true} to check the restored state against the snapshot's state hash, {@code false} to compute none
     * @throws IOException           if the snapshot does not fit the game, or a checked restore does not reach the snapshot's state hash
     * @throws IllegalStateException if a checked restore's snapshot has no state hash, or rebuilding the local state changed the state hash
     */
    public void restore(@NotNull StateSnapshotBuffer snapshot, boolean checked) throws IOException {
        this.restoreGame(snapshot, checked);
        this.notifyRestored();
    }

    /**
     * Confirms the ticks below a count, which no restore reaches: the effect journal, the per-tick machine inputs and the local action journal
     * drop their data of these ticks.
     *
     * @param ticks the number of ticks confirmed so far; a count lower than the current one changes nothing
     */
    public void confirm(int ticks) {
        Game current = this.game;

        this.effects.confirm(ticks);
        current.getMachineInputs().confirm(ticks);
        current.getLocalActions().confirm(ticks);
    }

    /**
     * Confirms only the effects of the ticks below a count ({@link TickEffects#confirm}). The per-tick machine inputs and the local actions stay.
     *
     * @param ticks the number of ticks whose effects are confirmed; a count lower than the current one changes nothing
     */
    public void confirmEffects(int ticks) {
        this.effects.confirm(ticks);
    }

    /**
     * Applies the live machine inputs that a restore kept ({@link MachineInputRecord#applyLiveValues()}), for a driver that hands the game back
     * to the client after it ran ticks again. Does nothing while a tick is prepared.
     */
    public void applyLiveInputs() {
        if (this.prepared) {
            return;
        }

        this.game.getMachineInputs().applyLiveValues();
    }

    /**
     * Drops the course from the game's tick on, after a restore: the frontier moves back to the tick, the per-tick machine inputs drop their
     * values from the tick on, the local action journal drops its pending actions and the effect journal drops its waiting effects.
     */
    public void dropCourse() {
        Game current = this.game;
        int tick = current.getClock().getTick();

        this.frontierTick = Math.min(this.frontierTick, tick);

        current.getMachineInputs().dropCourse(tick);
        current.getLocalActions().dropCourse();
        this.effects.dropCourse();
    }

    /**
     * Saves the state of the game and of the parts beside it between two ticks: the recorder, the parts added with {@link #addStatePart}, then the
     * inputs of the simulation if they are a {@link StatePart}. Only a driver that runs every tick once calls it
     * ({@link SimulationDriver#saveState()}).
     *
     * @return the created {@link SimulationState} instance
     * @throws IllegalStateException if the game cannot snapshot ({@link Game#canSnapshot()}), a tick failed or is prepared, or the recorder is no
     *                               {@link StatePart}
     */
    public @NotNull SimulationState saveState() {
        if (this.isFailed()) {
            throw Exceptions.newIllegalStateException("A tick of the game failed.");
        }

        if (this.prepared) {
            throw Exceptions.newIllegalStateException("The state of a game is saved between two ticks.");
        }

        List<StatePart> parts = new ArrayList<>();

        if (this.recorder instanceof StatePart part) {
            parts.add(part);
        } else if (this.recorder != null) {
            throw Exceptions.newIllegalStateException("The recorder of the game cannot save a state.");
        }

        parts.addAll(this.stateParts);

        if (this.inputs instanceof StatePart part) {
            parts.add(part);
        }

        return new SimulationState(this, parts);
    }

    /**
     * Restores a {@link SimulationState}: the game, its machine inputs, then the values beside it. The listeners are called last.
     *
     * @param snapshot      the snapshot of the game with its state hash
     * @param machineInputs the machine inputs ({@link MachineInputRecord#copyValues()})
     * @param parts         the saved values of the parts beside the game
     * @throws IOException           if the snapshot does not fit the game
     * @throws IllegalStateException if a part cannot go back to the tick; the game is unchanged then
     */
    void restoreState(@NotNull StateSnapshotBuffer snapshot, byte @NotNull [] machineInputs,
                      @NotNull List<StatePart.@NotNull SavedValues> parts) throws IOException {
        for (int index = 0; index < parts.size(); index++) {
            parts.get(index).checkRestore();
        }

        this.effects.dropQueued();

        this.restoreGame(snapshot, true);
        this.dropCourse();
        this.game.getMachineInputs().setValues(machineInputs);

        for (int index = 0; index < parts.size(); index++) {
            parts.get(index).restore();
        }

        this.notifyRestored();
    }

    /**
     * Restores the game from a snapshot as {@link #restore} does, without calling the listeners.
     */
    private void restoreGame(@NotNull StateSnapshotBuffer snapshot, boolean checked) throws IOException {
        Game current = this.game;

        this.prepared = false;

        this.closeTickHash();
        current.getLocalActions().setRunning(false);
        current.getMachineInputs().onRestore();
        snapshot.restore(current, checked);

        this.effects.rollback(current.getClock().getTick());
    }

    private void notifyRestored() {
        int tick = this.game.getClock().getTick();

        for (int index = 0; index < this.listeners.size(); index++) {
            this.listeners.get(index).onRestore(this.game, tick);
        }
    }

    private void runTick(boolean record) {
        Game current = this.game;
        int tick = current.getClock().getTick();
        HashPointListener listener = this.hashPointListener;

        this.prepareTick();

        try (var ignored = NoWaitSection.enter()) {
            this.inputs.prepare(current, tick);

            if (listener != null && this.hashSchedule.isHashTick(tick)) {
                listener.onHashPoint(tick);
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

            this.closeTickHash();
            current.getLocalActions().setRunning(false);
        }
    }

    /**
     * Applies the inputs of the running tick at its command point, after the recorder of a recorded tick receives the tick.
     */
    private void applyInputs() {
        TickRecorder target = this.recording ? this.recorder : null;

        if (target != null) {
            target.recordTick(this.runningTick, this.tickHash);
        }

        this.inputs.submitInputs(this.game, this.runningTick, this.sink);
        this.closeTickHash();
    }

    /**
     * Drops the shared hash of the prepared tick and keeps no later one until the next prepare: the commands or the phases of the tick change
     * the state, or a restore replaces it.
     */
    private void closeTickHash() {
        this.tickHashOpen = false;
        this.hashedTick   = NO_HASHED_TICK;
    }
}
