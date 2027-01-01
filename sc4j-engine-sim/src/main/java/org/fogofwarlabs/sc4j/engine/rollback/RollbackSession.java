package org.fogofwarlabs.sc4j.engine.rollback;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.base.work.ComputeLane;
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
 * Runs one machine's part of a tick-stamped engine network game over a {@link TickInputTransport}. Every participant sends one input per
 * tick, stamped with the tick it runs on, and every machine runs every confirmed tick with the same inputs, whatever delay and mode each one
 * chose ({@link DelayPolicy}, within the session's {@link SessionRules}). The session runs the game on a {@link Timeline} and exchanges state
 * hashes ({@link HashExchange}) and departures ({@link DepartureLog}).
 * <p>
 * A tick is confirmed once the input of every participant arrived. In {@link InputMode#DELAY} the session runs only confirmed ticks. In
 * {@link InputMode#ROLLBACK} it runs up to the rules' rollback depth past them with the missing remote inputs predicted
 * ({@link InputPrediction}); an input that differs from its prediction makes the timeline run the ticks from there again, at most
 * {@link #getResimulationBudget()} ticks per call. Only confirmed ticks are exchanged, recorded ({@link Simulation#setRecorder}) and reported
 * as departures. A participant's departure takes effect at the tick being confirmed when the session takes it, and every run of that tick hands
 * it over after the participant's input ({@link DepartureCommandType}). A game that cannot snapshot ({@link Game#canSnapshot()}) runs in
 * {@link InputMode#DELAY} only.
 * <p>
 * The timeline captures a snapshot every {@link #getSnapshotInterval()} ticks and keeps snapshots for the rules' rollback depth
 * ({@link Timeline#setRewindDepth}). Unless the interval is fixed ({@link #setSnapshotIntervalSetting}), the session chooses it from the measured
 * costs ({@link AdaptiveSnapshotInterval}) as its new ticks run in either input mode, starting at {@link Timeline#DEFAULT_SNAPSHOT_INTERVAL}. Its
 * delay policy and its interval chooser read the same cost model and frame limit ({@link #getCostModel()}). If the rules
 * allow {@link InputMode#ROLLBACK} and the game can snapshot, it also measures a capture after a few ticks without one
 * ({@link Timeline#setCaptureSampleTicks}), so the policy sees current capture costs while the ticks run confirmed; the samples take at most a small
 * share of the tick time ({@link Timeline#setCaptureSamplePercent}). It restores the game's start state a few times
 * ({@link Timeline#warmUpRestores}), so that the code of a restore is compiled before the first rollback. A rollback restores without a state
 * hash check unless {@link #setRestoreChecked} asks for one. The exchanged and recorded state hashes are the shared ones
 * ({@link Simulation#computeSharedTickHash()}). The measured costs are read through {@link #findTimelineCosts()}.
 * <p>
 * Determinism contract: the session's inputs are the only inputs of the simulation; the simulation state must be complete in the game's snapshot,
 * and a tick listener writes nothing the snapshot or the state hash covers.
 */
public final class RollbackSession implements NetworkSession {
    /**
     * The input slots kept beyond the ticks a rollback runs again.
     */
    private static final int SLOT_MARGIN = 2;
    /**
     * The state hashes of this machine kept beyond those of the delay and the rollback depth.
     */
    private static final int HASH_HISTORY_MARGIN = 4;
    /**
     * The tick of a session whose inputs wait for no hand-over.
     */
    private static final int NOT_PREPARED = -1;
    /**
     * The fewest ticks without a capture after which the timeline measures one.
     */
    private static final int CAPTURE_SAMPLE_TICKS = 8;
    /**
     * The share of the tick time that the timeline's capture samples take at most, in percent.
     */
    private static final int CAPTURE_SAMPLE_PERCENT = 1;
    /**
     * The restores of the present state at the session's start that compile the code of a restore before the first rollback.
     */
    private static final int RESTORE_WARM_UP = 16;

    private static final @NotNull Logger LOGGER = Logger.of(RollbackSession.class);

    /**
     * Hands over the inputs of every tick of the session's timeline from the input history.
     */
    private final class SessionInputs implements TickInputs {
        /**
         * Called before every run of a tick, between ticks. The inputs may complete the tick's commands here, such as with predicted ones.
         * <p>
         * Prepares the tick's inputs before the timeline captures the tick's snapshot.
         *
         * @param game the game in its state before the tick
         * @param tick the tick
         */
        @Override
        public void prepare(@NotNull Game game, int tick) {
            RollbackSession.this.prepareTick(tick);
        }

        /**
         * Hands over the commands of a tick at its command point, in their order.
         * <p>
         * Hands over every participant's input in execution order, confirmed or predicted.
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
     * Returns the most ticks a rollback runs again: the rules' rollback depth plus the snapshot interval less one.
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
    private final @NotNull NetworkEvents events;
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

    private final @NotNull RollbackCostModel costModel;
    private final @NotNull AdaptiveSnapshotInterval adaptiveSnapshotInterval;
    private @NotNull SnapshotIntervalSetting snapshotIntervalSetting;

    private @Nullable TickInputSlot recordingSlot;
    private int preparedTick;
    private int finalized;
    private boolean left;

    /**
     * Creates a {@link RollbackSession} instance of this machine's game before its first tick, over a new simulation of the game with unwrapped
     * inputs ({@link SessionInputsWrapper#NONE}).
     *
     * @param game       the game of this machine
     * @param transport  the transport of the session's participants
     * @param commands   the command types of the game by id, which decode the received inputs
     * @param roster     the participants in the transport's execution order, the local one included
     * @param rules      the session's rules, tick-stamped
     * @param policy     the choice of the local delay and mode
     * @param prediction the prediction of the missing remote inputs
     * @param events     the events of the network game, which call the listeners of the desyncs and departures
     * @throws IllegalArgumentException if the rules are not tick-stamped, the roster does not match the transport's participants, or the game cannot snapshot and the rules do not allow {@link InputMode#DELAY}
     * @throws UncheckedIOException     if the rules allow {@link InputMode#ROLLBACK} and the game's start state does not restore
     */
    public RollbackSession(@NotNull Game game,
                           @NotNull TickInputTransport transport,
                           @NotNull CommandRegistry<? extends CommandType<?>> commands,
                           @NotNull SessionRoster roster, @NotNull SessionRules rules,
                           @NotNull DelayPolicy policy, @NotNull InputPrediction prediction,
                           @NotNull NetworkEvents events) {
        this(new Simulation(game), SessionInputsWrapper.NONE, transport, commands, roster, rules, policy, prediction, events);
    }

    /**
     * Creates a {@link RollbackSession} instance over this machine's simulation before its first regular tick. The simulation was created
     * without inputs ({@link Simulation#Simulation(Game)}) and may have run the game's setup ticks; its tick listeners and recorder stay. The
     * session runs every tick with its inputs wrapped once by the wrapper ({@link SessionInputsWrapper#wrap}), with a chosen snapshot interval
     * that starts at {@link Timeline#DEFAULT_SNAPSHOT_INTERVAL} ({@link AdaptiveSnapshotInterval}).
     *
     * @param simulation the simulation of this machine's game, created without inputs
     * @param wrapper    the wrapper of the session's inputs into the inputs the simulation runs
     * @param transport  the transport of the session's participants
     * @param commands   the command types of the game by id, which decode the received inputs
     * @param roster     the participants in the transport's execution order, the local one included
     * @param rules      the session's rules, tick-stamped
     * @param policy     the choice of the local delay and mode
     * @param prediction the prediction of the missing remote inputs
     * @param events     the events of the network game, which call the listeners of the desyncs and departures
     * @throws IllegalArgumentException if the rules are not tick-stamped, the roster does not match the transport's participants, or the game cannot snapshot and the rules do not allow {@link InputMode#DELAY}
     * @throws IllegalStateException    if the simulation is bound to its inputs already or ran a regular tick
     * @throws UncheckedIOException     if the rules allow {@link InputMode#ROLLBACK} and the game's start state does not restore
     */
    public RollbackSession(@NotNull Simulation simulation, @NotNull SessionInputsWrapper wrapper,
                           @NotNull TickInputTransport transport,
                           @NotNull CommandRegistry<? extends CommandType<?>> commands,
                           @NotNull SessionRoster roster, @NotNull SessionRules rules,
                           @NotNull DelayPolicy policy, @NotNull InputPrediction prediction,
                           @NotNull NetworkEvents events) {
        Game game = simulation.getGame();
        boolean canSnapshot = game.canSnapshot();
        int depth = rules.getMaximumRollbackTicks();
        int rollbackTicks = computeRollbackTicks(rules, Timeline.DEFAULT_SNAPSHOT_INTERVAL);

        if (rules.getInputExchange() != InputExchange.TICK_STAMPED) {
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
        Timeline timeline = new Timeline(simulation, Timeline.DEFAULT_SNAPSHOT_INTERVAL);
        RollbackCostModel costModel = new RollbackCostModel(timeline.getCosts());

        this.transport = transport;
        this.roster    = roster;
        this.rules     = rules;
        this.clock     = game.getClock();

        this.outgoing   = new CommandTurnWriter(roster.getLocal().findPlayer());
        this.timeline   = timeline;
        this.departures = new DepartureLog(roster, simulation, events);
        this.hashes     = new HashExchange(roster, rules.getHashSchedule(),
                                           (rules.getMaximumDelay() + depth) / rules.getHashInterval() + HASH_HISTORY_MARGIN, this.outgoing,
                                           events);
        this.events     = events;
        this.history    = new InputHistory(roster, commands, prediction, rollbackTicks + SLOT_MARGIN);
        this.stamper    = new LocalInputStamper(transport, this.outgoing, commands, roster.getLocal(), rules, canSnapshot, policy,
                                                new DelayContext(rules, costModel, this.clock.getTickRate(),
                                                                 LocalInputStamper.clamp(policy.chooseInitial(rules), rules, canSnapshot)));
        this.timeSync   = new TimeSync(roster, this.departures, transport.findPeerTiming());

        this.inputs             = wrapper.wrap(sessionInputs);
        this.recordedInputs     = (recorded, tick, sink) -> this.requireRecordingSlot().submitTo(sink);
        this.recordedHash       = () -> this.requireStateHash(this.requireRecordingSlot());
        this.tickHash           = simulation::computeSharedTickHash;
        this.hashAtCommandPoint = this.inputs == sessionInputs;
        this.snapshotHashShared = !game.hasMachineState();

        this.resimulationBudget = rollbackTicks;

        this.costModel                = costModel;
        this.adaptiveSnapshotInterval = new AdaptiveSnapshotInterval(costModel);
        this.snapshotIntervalSetting  = SnapshotIntervalSetting.adaptive();

        this.recordingSlot = null;
        this.preparedTick  = NOT_PREPARED;
        this.finalized     = 0;
        this.left          = false;

        this.timeline.setRewindDepth(depth);

        if (canSnapshot && rules.isAllowed(InputMode.ROLLBACK)) {
            this.timeline.setCaptureSampleTicks(CAPTURE_SAMPLE_TICKS);
            this.timeline.setCaptureSamplePercent(CAPTURE_SAMPLE_PERCENT);
            this.timeline.warmUpRestores(RESTORE_WARM_UP);
        }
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
     * @return the sink of the local player's commands, sent with the input of the next tick plus the delay
     */
    @Override
    public @NotNull CommandSink getOutgoingSink() {
        return this.outgoing;
    }

    /**
     * @return the simulation of this machine's game
     */
    @Override
    public @NotNull Simulation getSimulation() {
        return this.timeline.getSimulation();
    }

    /**
     * Returns the number of ticks the game ran. It does not change while the driver goes back and runs earlier ticks again.
     *
     * @return the number of ticks
     */
    @Override
    public int getPresentTick() {
        return this.timeline.getPresentTick();
    }

    /**
     * @return the exchange of the confirmed state hashes, with the desync detection of the received ones
     */
    @Override
    public @NotNull HashExchange getHashExchange() {
        return this.hashes;
    }

    /**
     * @return the events of the network game, whose listeners the session calls for each desync it detects and each departure it takes from its transport
     */
    @Override
    public @NotNull NetworkEvents getEvents() {
        return this.events;
    }

    /**
     * @return the departures the session took from its transport so far, in their order, including a drop of the local participant by the others
     */
    @Override
    public @NotNull List<@NotNull PeerDeparture> getDepartures() {
        return this.departures.getDepartures();
    }

    /**
     * @return the transport's waiting state of the confirmed ticks, or {@code null} for a transport that never drops a participant
     */
    @Override
    public @Nullable WaitingState findWaitingState() {
        return this.transport.findWaitingState();
    }

    /**
     * @return what the session counted and the timeline measured so far
     */
    @Override
    public @NotNull SessionStatistics getStatistics() {
        DelayChoice choice = this.stamper.getChoice();
        TimelineCosts costs = this.timeline.getCosts();

        return new SessionStatistics(this.timeline.getTick(), this.history.getConfirmedTick(), choice.getDelay(), choice.getMode(),
                                     (int) costs.getRestoreCount(), (int) costs.getResimulatedTicks(), this.history.getMispredictionCount(),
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
     * Finds the measured costs of the timeline the session runs its game on, which a profile of the session reads.
     * <p>
     * Returns the costs of the session's timeline.
     *
     * @return the costs of the session's timeline
     */
    @Override
    public @NotNull TimelineCosts findTimelineCosts() {
        return this.timeline.getCosts();
    }

    /**
     * @return the costs of rollback mode from the timeline's measured costs, with the frame limit the delay policy and the interval chooser read
     */
    public @NotNull RollbackCostModel getCostModel() {
        return this.costModel;
    }

    /**
     * @return the current input delay and mode of the local inputs
     */
    public @NotNull DelayChoice getChoice() {
        return this.stamper.getChoice();
    }

    /**
     * @return the most ticks the session runs again in one call of {@link #runTick} or {@link #update}
     */
    public int getResimulationBudget() {
        return this.resimulationBudget;
    }

    /**
     * Sets the most ticks the session runs again in one call of {@link #runTick} or {@link #update}; a longer rollback continues at the next
     * calls. A change of the snapshot interval replaces the budget.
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
     * @return how the session takes its snapshot interval, {@link SnapshotIntervalSetting#adaptive()} unless set
     */
    public @NotNull SnapshotIntervalSetting getSnapshotIntervalSetting() {
        return this.snapshotIntervalSetting;
    }

    /**
     * Sets how the session takes the ticks between two snapshots of its timeline: a fixed interval from the next capture on
     * ({@link Timeline#setSnapshotInterval}), or an interval it chooses from the current one on ({@link AdaptiveSnapshotInterval}). A fixed
     * interval sets the re-simulation budget to the rules' rollback depth plus the interval less one. The held snapshots and the kept inputs stay.
     *
     * @param snapshotIntervalSetting the setting
     */
    public void setSnapshotIntervalSetting(@NotNull SnapshotIntervalSetting snapshotIntervalSetting) {
        this.snapshotIntervalSetting = snapshotIntervalSetting;

        snapshotIntervalSetting.apply(this);
    }

    /**
     * @return the chooser of the snapshot interval while the interval is not fixed
     */
    public @NotNull AdaptiveSnapshotInterval getAdaptiveSnapshotInterval() {
        return this.adaptiveSnapshotInterval;
    }

    /**
     * @return {@code true} if the session's timeline checks its restores against the captured state hashes, {@code false} otherwise
     */
    public boolean isRestoreChecked() {
        return this.timeline.isRestoreChecked();
    }

    /**
     * Sets whether the session's timeline checks its restores against the captured state hashes, from the next capture on
     * ({@link Timeline#setRestoreChecked}).
     *
     * @param restoreChecked {@code true} to check the restores, {@code false} to compute no state hash for them
     */
    public void setRestoreChecked(boolean restoreChecked) {
        this.timeline.setRestoreChecked(restoreChecked);
    }

    /**
     * Sets the compute lane of the driver's data-parallel work, such as the captures of its timeline. The game session that holds the driver
     * sets the lane of its work scope and clears it when it closes.
     * <p>
     * The session's timeline writes its captures through the lane ({@link Timeline#setCompute}).
     *
     * @param compute the compute lane, or {@code null} to run that work on the calling thread
     */
    @Override
    public void setCompute(@Nullable ComputeLane compute) {
        this.timeline.setCompute(compute);
    }

    /**
     * @return the tick {@link #runTick} runs next
     */
    public int getTick() {
        return this.timeline.getTick();
    }

    /**
     * @return the tick at whose start the session stamps the local commands submitted now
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
     * Runs the next tick of the simulation if it may run now.
     * <p>
     * Brings the game up to date ({@link #update}) and runs the next tick if it is confirmed or, in rollback mode, within the rollback depth.
     * Holds the tick if this machine runs ahead of the others.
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

        if (this.timeline.isDirty() || this.transport.findLocalDeparture() != null) {
            return false;
        }

        int confirmed = this.history.getConfirmedTick();

        if (confirmed > tick || this.stamper.getChoice().getMode() == InputMode.ROLLBACK &&
                                this.timeline.getPresentTick() - confirmed < this.rules.getMaximumRollbackTicks()) {
            this.history.requireSlot(tick, tick, this.finalized);
            this.timeline.advance(this.inputs);
            this.stamper.release(this.timeline.getPresentTick());
            this.adaptSnapshotInterval();

            return true;
        }

        return false;
    }

    /**
     * Brings the game up to date without running a new tick: takes the confirmed ticks and the arrived inputs, rolls back to the first tick
     * that ran with a wrong prediction and runs up to the present again within the re-simulation budget. If the others dropped this machine, reports
     * its departure once and changes nothing else.
     *
     * @return {@code true} if the game reached the present, {@code false} if the session left, or the re-simulation continues at the next call
     * @throws UncheckedIOException if a received input is not an input of the engine format with commands of the game, or a snapshot does not restore
     */
    @Override
    public boolean update() {
        if (this.left) {
            return false;
        }

        PeerDeparture localDeparture = this.transport.findLocalDeparture();

        if (localDeparture != null) {
            if (!this.departures.hasDeparted(localDeparture.getPeer())) {
                int tick = this.timeline.getTick();

                LOGGER.info("ROLLBACK: {0} at tick {1}.", localDeparture, tick);
                this.departures.report(localDeparture, tick);
            }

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
     * Leaves the session through its transport ({@link LockstepTransport#leave}).
     * <p>
     * The session runs no further tick.
     *
     * @param reason the departure reason, such as {@link DepartureReason#LEAVE}
     */
    @Override
    public void leave(@NotNull DepartureReason reason) {
        if (!this.left) {
            this.left = true;

            this.transport.leave(reason);
        }
    }

    /**
     * Drops the overdue participants on a person's request ({@link LockstepTransport#dropWaitingPeers()}).
     */
    @Override
    public void dropWaitingPeers() {
        this.transport.dropWaitingPeers();
    }

    /**
     * Fixes the ticks between two snapshots of the session's timeline from the next capture on, with the input slots and the re-simulation
     * budget of the interval.
     *
     * @param snapshotInterval the ticks between two snapshots, at least {@code 1}
     */
    void fixSnapshotInterval(int snapshotInterval) {
        this.timeline.setSnapshotInterval(snapshotInterval);
        this.applySnapshotInterval(snapshotInterval);
    }

    /**
     * Takes the snapshot interval of the next captures from the setting, which lets the chooser of an adaptive interval take the timeline's
     * measurements, and applies a changed interval.
     */
    private void adaptSnapshotInterval() {
        int current = this.timeline.getSnapshotInterval();
        int chosen = this.snapshotIntervalSetting.chooseTicks(this.adaptiveSnapshotInterval, current, this.timeline.getPresentTick(),
                                                              this.timeline.getConfirmedTick(), this.clock.getTickRate());

        if (chosen == current) {
            return;
        }

        LOGGER.debug("ROLLBACK: snapshot interval {0} instead of {1} at tick {2}.", chosen, current, this.timeline.getPresentTick());

        this.timeline.setSnapshotInterval(chosen);
        this.applySnapshotInterval(chosen);
    }

    /**
     * Sets the input slots and the re-simulation budget for a snapshot interval: the rules' rollback depth plus the interval less one.
     */
    private void applySnapshotInterval(int snapshotInterval) {
        int rollbackTicks = computeRollbackTicks(this.rules, snapshotInterval);

        this.history.ensureCapacity(rollbackTicks + SLOT_MARGIN);

        this.resimulationBudget = rollbackTicks;
    }

    /**
     * Takes every tick the transport confirmed up to the tick about to run, checks the received state hashes and marks a tick that ran with
     * another input as dirty.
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
     * Takes the transport's departures. A departure takes effect at the tick being confirmed and marks it dirty if it ran; the local
     * participant's own departure is reported at once.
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
     * Prepares a run of a tick: fills its missing inputs, puts the departures that take effect at the tick into the departed players' inputs,
     * reports them and finalizes the confirmed ticks before it. A confirmed tick not recorded yet is recorded here; an unconfirmed tick takes its
     * state hash here if it is read and not taken at the command point.
     */
    private void prepareTick(int tick) {
        TickInputSlot slot = this.history.getSlot(tick);
        boolean speculative = tick >= this.history.getConfirmedTick();

        this.history.fill(slot, this.stamper, this.departures);

        for (int index = 0; index < this.roster.getCount(); index++) {
            slot.setDeparting(index, this.departures.isDepartureTick(index, tick));
        }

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
     * Hands over the inputs of a prepared tick at its command point. Without a wrapper, an unconfirmed tick takes its state hash here if it is
     * read, from its snapshot if the snapshot holds the shared hash.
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
        TickRecorder recorder = this.timeline.getSimulation().findRecorder();

        return this.hashes.isHashTick(tick) || (recorder != null && recorder.isHashTick(tick));
    }

    /**
     * Records the hash points and the recording of the confirmed ticks that ran unconfirmed, up to a limit, in tick order.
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
     * Records this machine's state hash of a final tick in the hash exchange if the tick is a hash tick.
     */
    private void recordHashPoint(@NotNull TickInputSlot slot) {
        if (this.hashes.isHashTick(slot.getTick())) {
            this.hashes.record(slot.getTick(), this.requireStateHash(slot), this.timeline.getTick());
        }
    }

    /**
     * Returns the state hash of the last run of a tick.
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
