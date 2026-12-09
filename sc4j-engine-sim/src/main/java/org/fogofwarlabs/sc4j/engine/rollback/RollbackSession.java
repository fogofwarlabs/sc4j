package org.fogofwarlabs.sc4j.engine.rollback;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.tick.GameClock;
import org.fogofwarlabs.sc4j.engine.lockstep.*;
import org.fogofwarlabs.sc4j.engine.session.*;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.TickInputs;
import org.fogofwarlabs.sc4j.engine.simulation.TickRecorder;
import org.fogofwarlabs.sc4j.engine.timeline.Timeline;
import org.fogofwarlabs.sc4j.engine.timeline.TimelineCosts;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.UncheckedIOException;
import java.util.List;
import java.util.function.LongSupplier;

/**
 * Runs one machine's part of a tick-stamped engine network game over a {@link TickInputTransport}: every participant sends one input per
 * tick, stamped with the tick it runs on, and every machine runs every confirmed tick with the same inputs, whatever delay and mode each one
 * chose ({@link DelayPolicy}, within the session's {@link SessionRules}). The session orchestrates shared parts: the game's {@link Timeline},
 * the inputs of the reachable ticks (its input history), the sender of the local inputs (its stamper), the speed balance against the others
 * (its time sync over the transport's {@link org.fogofwarlabs.sc4j.engine.session.PeerTiming}), the state hash exchange
 * ({@link HashExchange}) and the departures ({@link DepartureLog}).
 * <p>
 * A tick is confirmed once the input of every participant arrived. In {@link InputMode#DELAY} the session runs only confirmed ticks; in
 * {@link InputMode#ROLLBACK} it runs up to the rules' rollback depth past them with the missing remote inputs predicted
 * ({@link InputPrediction}), and an input that arrives different from its prediction makes the timeline run the ticks from there again, at
 * most {@link #getResimulationBudget()} ticks per call. Only confirmed ticks count: the exchanged state hashes, the recording of the
 * simulation's recorder ({@link Simulation#setRecorder}) and the departures, which the listener hears at the tick they take effect.
 * <p>
 * The timeline captures a snapshot every {@link #getSnapshotInterval()} ticks, a choice of this machine that needs no agreement since it changes
 * no confirmed tick: a rollback restores the nearest snapshot at or before the first tick to run again, so it runs up to the rules' rollback
 * depth plus the interval less one tick, and the delay policy sees the interval in the timeline's costs. The timeline's rewind depth is the rules'
 * rollback depth ({@link Timeline#setRewindDepth}): it holds snapshot buffers for the snapshots of that depth plus {@value Timeline#SPARE_BUFFERS},
 * whatever the length of the game, and reuses them for its captures. A tick that runs before it is confirmed
 * takes its state hash only where the hash exchange or the simulation's recorder reads it ({@link TickRecorder#isHashTick}); the recorder is
 * set before the first tick. A rollback restores without computing a state hash unless this machine asks for checked restores
 * ({@link #setRestoreChecked}).
 * <p>
 * The delay follows the game's speed: at every new tick the policy's context takes the tick duration of the game's clock at the present tick
 * ({@link GameClock#getTickRate()}), which a command changes at the tick it runs at on every machine and a restore of the timeline brings back
 * with the restored tick.
 * <p>
 * The session runs on the game's own simulation and tick loop when it is created over them: the {@link SessionInputsWrapper} wraps the
 * session's inputs into the inputs the timeline runs, and a game whose tick has phases of its own around the command point runs them there;
 * the session takes a tick's state hash when it prepares the tick, between ticks. A game that cannot snapshot ({@link Game#canSnapshot()}) runs in
 * {@link InputMode#DELAY} only, whatever the policy chooses: its timeline never captures a snapshot.
 * <p>
 * The exchanged and recorded state hashes are the shared ones ({@link Simulation#computeSharedTickHash()}): they leave out the parts of the
 * game that the tick code writes by the machine it runs on, so machines with another local player stay in sync. The snapshots and their checks
 * keep the full state hash.
 * <p>
 * Determinism contract: the session's inputs are the only inputs of the simulation; the game state must be complete in the game's snapshot,
 * and a tick listener writes nothing the snapshot or the state hash covers.
 */
public final class RollbackSession implements NetworkSession {
    /**
     * The input slots kept beyond the ticks a rollback runs again: the tick about to run and the tick whose recording waits.
     */
    private static final int SLOT_MARGIN = 2;
    /**
     * The local state hashes kept beyond those of the delay and the rollback depth.
     */
    private static final int HASH_HISTORY_MARGIN = 4;
    /**
     * The tick of a session whose inputs wait for no hand-over.
     */
    private static final int NOT_PREPARED = -1;

    private static final @NotNull Logger LOGGER = Logger.of(RollbackSession.class);

    /**
     * Hands over the inputs of every tick of the session's timeline from the input history.
     */
    private final class SessionInputs implements TickInputs {
        /**
         * Called before every run of a tick, before the timeline captures the tick's snapshot: fills the missing inputs, reports the
         * departures of the tick, records the confirmed ticks before it and takes the tick's state hash if it runs confirmed.
         *
         * @param game the game in its state before the tick
         * @param tick the tick
         */
        @Override
        public void prepare(@NotNull Game game, int tick) {
            RollbackSession.this.prepareTick(tick);
        }

        /**
         * Hands over the commands of the tick at its command point, in their order: every participant's input in execution order, confirmed or
         * predicted. A tick that runs before it is confirmed under a wrapper that runs these inputs as they are takes the state hash of its run
         * here.
         *
         * @param game the game in its state before the tick's commands
         * @param tick the tick
         * @param sink the sink of the commands, which executes them
         * @throws IllegalStateException if the tick's run was not prepared or its commands were handed over already
         */
        @Override
        public void submitInputs(@NotNull Game game, int tick, @NotNull CommandSink sink) {
            RollbackSession.this.submitTick(tick, sink);
        }
    }

    /**
     * Returns the most ticks a rollback runs again: the rules' rollback depth plus the ticks a restore lies before the first tick to run
     * again, at most the snapshot interval less one.
     */
    private static int computeRollbackTicks(@NotNull SessionRules rules, int snapshotInterval) {
        return rules.getMaximumRollbackTicks() + snapshotInterval - 1;
    }


    private final @NotNull TickInputTransport transport;
    private final @NotNull SessionRoster roster;
    private final @NotNull SessionRules rules;
    private final @NotNull GameClock clock;

    private final @NotNull CommandTurnWriter outgoing;
    private final @NotNull Timeline timeline;
    private final @NotNull DepartureLog departures;
    private final @NotNull HashExchange hashes;
    private final @NotNull InputHistory history;
    private final @NotNull LocalInputStamper stamper;
    private final @NotNull TimeSync timeSync;

    private final @NotNull TickInputs inputs;
    private final @NotNull TickInputs recordedInputs;
    private final @NotNull LongSupplier recordedHash;
    private final @NotNull LongSupplier tickHash;
    private final boolean hashAtCommandPoint;
    private final boolean snapshotHashShared;

    private int resimulationBudget;

    private @Nullable TickInputSlot recordingSlot;
    private int preparedTick;
    private int finalized;
    private boolean left;

    /**
     * Creates a {@link RollbackSession} instance of this machine's game before its first tick, with the policy's initial choice. The session
     * creates the game's simulation and runs over it as the session over a simulation does, with the session's inputs as they are
     * ({@link SessionInputsWrapper#NONE}).
     *
     * @param game              the game of this machine
     * @param transport         the transport of the session's participants
     * @param commands          the command types of the game by id, which decode the received inputs
     * @param roster            the participants in the transport's execution order, the local one included
     * @param rules             the session's rules, tick-stamped
     * @param policy            the choice of the local delay and mode
     * @param prediction        the prediction of the missing remote inputs
     * @param desyncListener    the receiver of detected desyncs, or {@code null} to only count them
     * @param departureListener the receiver of the transport's departures, or {@code null} to only keep them ({@link #getDepartures()})
     * @throws IllegalArgumentException if the rules are not tick-stamped, the roster does not match the transport's participants, or the game
     *                                  cannot snapshot and the rules do not allow {@link InputMode#DELAY}
     */
    public RollbackSession(@NotNull Game game,
                           @NotNull TickInputTransport transport,
                           @NotNull CommandRegistry<? extends CommandType<?>> commands,
                           @NotNull SessionRoster roster, @NotNull SessionRules rules,
                           @NotNull DelayPolicy policy, @NotNull InputPrediction prediction,
                           @Nullable DesyncListener desyncListener, @Nullable PeerDepartureListener departureListener) {
        this(new Simulation(game), SessionInputsWrapper.NONE, transport, commands, roster, rules, policy, prediction, desyncListener, departureListener);
    }

    /**
     * Creates a {@link RollbackSession} instance over this machine's simulation before its first regular tick, with the policy's initial choice:
     * the simulation was created without inputs ({@link Simulation#Simulation(Game)}) and may have run the game's setup ticks. The session binds
     * the simulation's inputs to its timeline, with a snapshot before every tick that runs before it is confirmed
     * ({@link Timeline#DEFAULT_SNAPSHOT_INTERVAL}) until {@link #setSnapshotInterval} chooses another interval, and runs every tick with the
     * session's inputs wrapped once by the wrapper ({@link SessionInputsWrapper#wrap}). The simulation's tick listeners and recorder stay.
     * <p>
     * A game that cannot snapshot ({@link Game#canSnapshot()}) runs in {@link InputMode#DELAY} only: every choice of the policy is clamped to it.
     *
     * @param simulation        the simulation of this machine's game, created without inputs
     * @param wrapper           the wrapper of the session's inputs into the inputs the simulation runs
     * @param transport         the transport of the session's participants
     * @param commands          the command types of the game by id, which decode the received inputs
     * @param roster            the participants in the transport's execution order, the local one included
     * @param rules             the session's rules, tick-stamped
     * @param policy            the choice of the local delay and mode
     * @param prediction        the prediction of the missing remote inputs
     * @param desyncListener    the receiver of detected desyncs, or {@code null} to only count them
     * @param departureListener the receiver of the transport's departures, or {@code null} to only keep them ({@link #getDepartures()})
     * @throws IllegalArgumentException if the rules are not tick-stamped, the roster does not match the transport's participants, or the game
     *                                  cannot snapshot and the rules do not allow {@link InputMode#DELAY}
     * @throws IllegalStateException    if the simulation is bound to its inputs already or ran a regular tick
     */
    public RollbackSession(@NotNull Simulation simulation, @NotNull SessionInputsWrapper wrapper,
                           @NotNull TickInputTransport transport,
                           @NotNull CommandRegistry<? extends CommandType<?>> commands,
                           @NotNull SessionRoster roster, @NotNull SessionRules rules,
                           @NotNull DelayPolicy policy, @NotNull InputPrediction prediction,
                           @Nullable DesyncListener desyncListener, @Nullable PeerDepartureListener departureListener) {
        Game game = simulation.getGame();
        boolean canSnapshot = game.canSnapshot();
        int depth = rules.getMaximumRollbackTicks();
        int rollbackTicks = computeRollbackTicks(rules, Timeline.DEFAULT_SNAPSHOT_INTERVAL);

        if (rules.getKind() != SessionKind.TICK_STAMPED) {
            throw Exceptions.newIllegalArgumentException("A rollback session runs tick-stamped rules, not {0}.", rules);
        }

        if (!roster.getPeers().equals(transport.getPeers())) {
            throw Exceptions.newIllegalArgumentException("The roster {0} does not match the transport's participants {1}.",
                                                         roster, transport.getPeers());
        }

        if (!canSnapshot && !rules.isAllowed(InputMode.DELAY)) {
            throw Exceptions.newIllegalArgumentException("A game that cannot snapshot runs in DELAY mode, which the rules {0} do not allow.", rules);
        }

        TickInputs sessionInputs = new SessionInputs();

        this.transport = transport;
        this.roster    = roster;
        this.rules     = rules;
        this.clock     = game.getClock();

        this.outgoing   = new CommandTurnWriter(roster.getLocal().getPlayer());
        this.timeline   = new Timeline(simulation, Timeline.DEFAULT_SNAPSHOT_INTERVAL);
        this.departures = new DepartureLog(roster, simulation, departureListener);
        this.hashes     = new HashExchange(roster, rules.getHashSchedule(),
                                           (rules.getMaximumDelay() + depth) / rules.getHashInterval() + HASH_HISTORY_MARGIN, this.outgoing,
                                           desyncListener);
        this.history    = new InputHistory(roster, commands, prediction, rollbackTicks + SLOT_MARGIN);
        this.stamper    = new LocalInputStamper(transport, this.outgoing, commands, roster.getLocal(), rules, canSnapshot, policy,
                                                new DelayContext(rules, this.timeline.getCosts(), this.clock.getTickRate(),
                                                                 LocalInputStamper.clamp(policy.chooseInitial(rules), rules, canSnapshot)));
        this.timeSync   = new TimeSync(roster, this.departures, transport.getPeerTiming());

        this.inputs             = wrapper.wrap(sessionInputs);
        this.recordedInputs     = (recorded, tick, sink) -> this.requireRecordingSlot().submitTo(sink);
        this.recordedHash       = () -> this.requireStateHash(this.requireRecordingSlot());
        this.tickHash           = simulation::computeSharedTickHash;
        this.hashAtCommandPoint = this.inputs == sessionInputs;
        this.snapshotHashShared = !game.hasMachineState();

        this.resimulationBudget = rollbackTicks;

        this.recordingSlot = null;
        this.preparedTick  = NOT_PREPARED;
        this.finalized     = 0;
        this.left          = false;

        this.timeline.setRewindDepth(depth);
    }

    /**
     * @return the participants of the session in execution order, the local one included
     */
    @Override
    public @NotNull SessionRoster getRoster() {
        return this.roster;
    }

    /**
     * @return the rules of the session, the same on every machine
     */
    @Override
    public @NotNull SessionRules getRules() {
        return this.rules;
    }

    /**
     * @return the sink of the local player's commands: they go out with the input of the next tick plus the delay
     */
    @Override
    public @NotNull CommandSink getOutgoingSink() {
        return this.outgoing;
    }

    /**
     * @return the simulation of this machine's game, which the session's timeline runs with every participant's input of each tick
     */
    @Override
    public @NotNull Simulation getSimulation() {
        return this.timeline.getSimulation();
    }

    /**
     * @return the exchange of the confirmed state hashes, with the desync detection of the received ones
     */
    @Override
    public @NotNull HashExchange getHashExchange() {
        return this.hashes;
    }

    /**
     * @return the departures the session took from its transport so far, in their order
     */
    @Override
    public @NotNull List<@NotNull PeerDeparture> getDepartures() {
        return this.departures.getDepartures();
    }

    /**
     * @return the transport's waiting state of the confirmed ticks, or {@code null} for a transport that never drops a participant
     */
    @Override
    public @Nullable WaitingState getWaitingState() {
        return this.transport.getWaitingState();
    }

    /**
     * @return what the session counted and the timeline measured so far
     */
    @Override
    public @NotNull SessionStatistics getStatistics() {
        DelayChoice choice = this.stamper.getChoice();
        TimelineCosts costs = this.timeline.getCosts();

        return new SessionStatistics(this.timeline.getTick(), this.history.getConfirmedTick(), choice.getDelay(), choice.getMode(),
                                     this.timeline.getRestoreCount(), this.timeline.getResimulatedTicks(), this.history.getMispredictionCount(),
                                     this.timeSync.getHoldCount(),
                                     costs.getCaptureNanos(), costs.getRestoreNanos(), costs.getSimulationNanos());
    }

    /**
     * @return {@code true} if every tick that ran is confirmed and ran with its confirmed inputs, {@code false} otherwise
     */
    @Override
    public boolean isSettled() {
        int present = this.timeline.getPresentTick();

        return this.history.getConfirmedTick() >= present && this.timeline.getTick() == present && !this.timeline.isDirty();
    }

    /**
     * @return what the session's timeline measured on this machine: the captures, restores and ticks, the kept snapshot bytes and the capture of
     *         each part of the game's state ({@link TimelineCosts#getPartCosts()})
     */
    public @NotNull TimelineCosts getCosts() {
        return this.timeline.getCosts();
    }

    /**
     * @return the current input delay and mode of the local inputs
     */
    public @NotNull DelayChoice getChoice() {
        return this.stamper.getChoice();
    }

    /**
     * @return the most ticks the session runs again in one call of {@link #runTick} or {@link #update}, unless set the ticks of the deepest
     *         rollback ({@link #setSnapshotInterval})
     */
    public int getResimulationBudget() {
        return this.resimulationBudget;
    }

    /**
     * Sets the most ticks the session runs again in one call of {@link #runTick} or {@link #update}; a longer rollback continues at the next
     * calls. A later {@link #setSnapshotInterval} replaces the budget.
     *
     * @param resimulationBudget the ticks, at least {@code 1}
     * @throws IllegalArgumentException if the budget is below {@code 1}
     */
    public void setResimulationBudget(int resimulationBudget) {
        if (resimulationBudget < 1) {
            throw Exceptions.newIllegalArgumentException("Invalid re-simulation budget: {0}", resimulationBudget);
        }

        this.resimulationBudget = resimulationBudget;
    }

    /**
     * @return the ticks between two snapshots of the session's timeline
     */
    public int getSnapshotInterval() {
        return this.timeline.getSnapshotInterval();
    }

    /**
     * Sets the ticks between two snapshots of the session's timeline from the next capture on ({@link Timeline#setSnapshotInterval}), a choice of
     * this machine: a longer interval captures less often and makes a rollback run up to the interval less one tick more. The session keeps the
     * inputs of every tick such a rollback runs again, and sets the re-simulation budget to the ticks of the deepest rollback: the rules' rollback
     * depth plus the interval less one, replacing a budget set before ({@link #setResimulationBudget}).
     * <p>
     * The interval may change at any time; the held snapshots and the kept inputs stay. After a change to a shorter interval, a rollback from a
     * snapshot captured at the longer one runs its ticks over several calls.
     *
     * @param snapshotInterval the ticks between two snapshots, at least {@code 1}
     * @throws IllegalArgumentException if the interval is below {@code 1}
     */
    public void setSnapshotInterval(int snapshotInterval) {
        this.timeline.setSnapshotInterval(snapshotInterval);

        int rollbackTicks = computeRollbackTicks(this.rules, snapshotInterval);

        this.history.ensureCapacity(rollbackTicks + SLOT_MARGIN);
        this.resimulationBudget = rollbackTicks;
    }

    /**
     * @return {@code true} if the session's timeline checks its restores against the captured state hashes, {@code false} otherwise
     */
    public boolean isRestoreChecked() {
        return this.timeline.isRestoreChecked();
    }

    /**
     * Sets whether the session's timeline checks its restores against the captured state hashes, from the next capture on
     * ({@link Timeline#setRestoreChecked}): a choice of this machine that changes no confirmed tick. A checked rollback fails when the restored
     * game does not reach the state hash of the snapshot's tick; it costs a state hash at every capture and at least one at every rollback, and a
     * tick whose snapshot holds its state hash takes that one where the hash exchange or the recorder reads it.
     *
     * @param restoreChecked {@code true} to check the restores, {@code false} to compute no state hash for them
     */
    public void setRestoreChecked(boolean restoreChecked) {
        this.timeline.setRestoreChecked(restoreChecked);
    }

    /**
     * @return the ticks that ran in the current timeline: the tick {@link #runTick} runs next
     */
    public int getTick() {
        return this.timeline.getTick();
    }

    /**
     * @return the tick at whose start the session stamps the local commands submitted now: they run at that tick plus the delay, or at the first tick without a sent input if that is later
     */
    public int getStampTick() {
        return this.stamper.getStampTick();
    }

    /**
     * @return the ticks whose inputs are all confirmed
     */
    public int getConfirmedTick() {
        return this.history.getConfirmedTick();
    }


    /**
     * Runs the next tick of the game if it may run now. Each call first brings the game up to date ({@link #update}). Then it holds the
     * tick if this machine runs ahead of the others; otherwise it stamps the local commands and runs the next tick if it is confirmed, or, in
     * rollback mode within the rollback depth, with the missing inputs predicted.
     *
     * @return {@code true} if a new tick ran, {@code false} otherwise (re-simulation continues, the tick is held, or the session waits)
     * @throws UncheckedIOException if a received input is not an input of the engine format with commands of the game, or a snapshot does not restore
     */
    @Override
    public boolean runTick() {
        if (!this.update() || this.timeSync.isHolding(this.timeline.getPresentTick())) {
            return false;
        }

        int tick = this.timeline.getTick();

        this.stamper.stamp(tick, this.clock.getTickRate(), this.timeSync.getWorstRoundTripMillis());
        this.receiveConfirmedInputs();

        if (this.timeline.isDirty() || this.transport.getLocalDeparture() != null) {
            return false;
        }

        int confirmed = this.history.getConfirmedTick();

        if (confirmed > tick || this.stamper.getChoice().getMode() == InputMode.ROLLBACK &&
                                this.timeline.getPresentTick() - confirmed < this.rules.getMaximumRollbackTicks()) {
            this.history.requireSlot(tick, tick, this.finalized);
            this.timeline.advance(this.inputs);
            this.stamper.release(this.timeline.getPresentTick());

            return true;
        }

        return false;
    }

    /**
     * Brings the game up to date without running a new tick: takes the confirmed ticks and the inputs that arrived, rolls the game back to
     * the first tick that ran with a wrong prediction and runs the ticks up to the present again within the re-simulation budget. A client
     * that stops at a tick (the end of a game, a pause) calls it until the session {@link #isSettled()}.
     *
     * @return {@code true} if the game reached the present, {@code false} if the session left, or the re-simulation continues at the next call
     * @throws UncheckedIOException if a received input is not an input of the engine format with commands of the game, or a snapshot does not restore
     */
    @Override
    public boolean update() {
        if (this.left || this.transport.getLocalDeparture() != null) {
            return false;
        }

        this.timeSync.reportTick(this.timeline.getPresentTick());
        this.receiveConfirmedInputs();

        int wrong = this.history.correct(this.transport, this.departures, this.timeline.getPresentTick(), this.timeline.getTick());

        if (wrong != InputHistory.NO_TICK) {
            this.timeline.setInputs(wrong, this.inputs);
        }

        if (!this.timeline.resimulate(this.resimulationBudget)) {
            return false;
        }

        this.finalizeTicks(this.timeline.getTick());

        return true;
    }

    /**
     * Leaves the session through the transport ({@link LockstepTransport#leave}); the session runs no further tick.
     *
     * @param reason the departure reason
     */
    @Override
    public void leave(@NotNull DepartureReason reason) {
        if (!this.left) {
            this.left = true;
            this.transport.leave(reason);
        }
    }

    /**
     * Drops the overdue participants on a person's request ({@link LockstepTransport#dropWaitingPeers}).
     */
    @Override
    public void dropWaitingPeers() {
        this.transport.dropWaitingPeers();
    }

    /**
     * Takes every tick the transport confirmed up to the tick about to run: replaces the inputs the session ran with the confirmed ones, checks
     * their state hashes, marks a tick that ran with another input as dirty in the timeline and confirms the tick there.
     */
    private void receiveConfirmedInputs() {
        while (this.history.getConfirmedTick() <= this.timeline.getTick()) {
            List<PeerTurn> turns = this.transport.receiveTurns();

            this.takeDepartures();

            if (turns == null) {
                return;
            }

            int tick = this.history.getConfirmedTick();
            int running = this.timeline.getTick();

            if (this.history.confirm(turns, this.stamper, running, this.finalized)) {
                this.timeline.setInputs(tick, this.inputs);
            }

            TickInputSlot slot = this.history.getSlot(tick);

            for (int index = 0; index < this.roster.getCount(); index++) {
                if (slot.isReceived(index)) {
                    this.hashes.check(slot.getInput(index), running);
                }
            }

            this.timeline.confirm(this.history.getConfirmedTick());
        }
    }

    /**
     * Takes the transport's departures: a departure takes effect at the tick being confirmed, and the listener hears it with the game in its
     * state before that tick; the local participant's own departure is heard at once. A departure of a tick that ran makes the tick dirty in
     * the timeline, which rolls the game back to it.
     */
    private void takeDepartures() {
        List<PeerDeparture> taken = this.transport.takeDepartures();

        for (int index = 0; index < taken.size(); index++) {
            PeerDeparture departure = taken.get(index);
            int tick = this.history.getConfirmedTick();

            LOGGER.info("ROLLBACK: {0} at tick {1}.", departure, tick);

            if (departure.getPeer() == this.roster.getLocal().getPeer()) {
                this.departures.report(departure, this.timeline.getTick());

                continue;
            }

            this.departures.take(departure, tick);

            if (tick < this.timeline.getTick()) {
                this.timeline.setInputs(tick, this.inputs);
            }
        }
    }

    /**
     * Prepares a run of a tick, before the timeline captures its snapshot: fills its missing inputs, reports its departures, records the
     * confirmed ticks before it and, for a confirmed tick not recorded yet, takes its state hash at a hash tick, records its hash point and
     * records it, between ticks before its commands. A recorded tick that runs again from an earlier snapshot keeps its hash and its recording.
     * A tick that runs before it is confirmed under a wrapper with phases of its own takes its state hash here where it is read once the tick is
     * final.
     */
    private void prepareTick(int tick) {
        TickInputSlot slot = this.history.getSlot(tick);
        boolean speculative = tick >= this.history.getConfirmedTick();

        this.history.fill(slot, this.stamper, this.departures);
        this.departures.notifyDue(tick);
        this.finalizeTicks(tick);

        slot.startRun(speculative);
        this.preparedTick = tick;

        if (speculative && !this.hashAtCommandPoint && this.isHashRead(tick)) {
            slot.setStateHash(this.tickHash.getAsLong());
        }

        if (speculative || tick != this.finalized) {
            return;
        }

        if (this.hashes.isHashTick(tick)) {
            slot.setStateHash(this.tickHash.getAsLong());
        }

        this.recordHashPoint(slot);
        this.recordTick(slot, slot.isHashed() ? this.recordedHash : this.tickHash);
        this.finalized = tick + 1;
    }

    /**
     * Hands over the inputs of a prepared tick at its command point. Under a wrapper that runs the session's inputs as they are, it takes the state
     * hash of a tick that runs before it is confirmed where it is read once the tick is final: the one of its snapshot if the snapshot holds it
     * and the game has no local state hash part, as the game changed nothing between ticks and the command point.
     */
    private void submitTick(int tick, @NotNull CommandSink sink) {
        if (tick != this.preparedTick) {
            throw Exceptions.newIllegalStateException("The inputs of tick {0} are handed over without their prepare or twice.", tick);
        }

        TickInputSlot slot = this.history.getSlot(tick);

        this.preparedTick = NOT_PREPARED;

        if (slot.isSpeculative() && this.hashAtCommandPoint && this.isHashRead(tick)) {
            boolean snapshotHash = this.snapshotHashShared && this.timeline.hasSnapshotHash(tick);

            slot.setStateHash(snapshotHash ? this.timeline.getSnapshotHash(tick) : this.tickHash.getAsLong());
        }

        slot.submitTo(sink);
    }

    /**
     * Tests whether the state hash of a tick is read once the tick is final: at a hash tick of the exchange, or where the simulation's recorder
     * reads it.
     */
    private boolean isHashRead(int tick) {
        TickRecorder recorder = this.timeline.getSimulation().getRecorder();

        return this.hashes.isHashTick(tick) || (recorder != null && recorder.isHashTick(tick));
    }

    /**
     * Finalizes the ticks that ran before they were confirmed, up to a limit: their state hash points and their recording with the hash of
     * their last run, in tick order.
     */
    private void finalizeTicks(int limit) {
        int end = Math.min(this.history.getConfirmedTick(), limit);

        while (this.finalized < end) {
            TickInputSlot slot = this.history.getSlot(this.finalized);

            this.recordHashPoint(slot);
            this.recordTick(slot, this.recordedHash);

            this.finalized++;
        }
    }

    /**
     * Records the local state hash of a final tick at every hash tick in the hash exchange.
     */
    private void recordHashPoint(@NotNull TickInputSlot slot) {
        if (this.hashes.isHashTick(slot.getTick())) {
            this.hashes.record(slot.getTick(), this.requireStateHash(slot), this.timeline.getTick());
        }
    }

    /**
     * Returns the state hash of the last run of a tick, which a run takes where the hash is read once the tick is final.
     */
    private long requireStateHash(@NotNull TickInputSlot slot) {
        if (!slot.isHashed()) {
            throw Exceptions.newIllegalStateException("Tick {0} of the rollback session ran without its state hash.", slot.getTick());
        }

        return slot.getStateHash();
    }

    /**
     * Records a final tick in the simulation's recorder with the commands of its slot.
     */
    private void recordTick(@NotNull TickInputSlot slot, @NotNull LongSupplier hash) {
        this.recordingSlot = slot;

        try {
            this.timeline.getSimulation().recordTick(slot.getTick(), hash, this.recordedInputs);
        } finally {
            this.recordingSlot = null;
        }
    }

    private @NotNull TickInputSlot requireRecordingSlot() {
        TickInputSlot slot = this.recordingSlot;

        if (slot == null) {
            throw Exceptions.newIllegalStateException("The rollback session records no tick now.");
        }

        return slot;
    }
}
