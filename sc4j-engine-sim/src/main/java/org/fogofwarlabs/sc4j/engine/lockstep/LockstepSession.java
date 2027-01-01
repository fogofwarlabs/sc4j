package org.fogofwarlabs.sc4j.engine.lockstep;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.session.*;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.SimulationState;
import org.fogofwarlabs.sc4j.engine.simulation.TickInputs;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Arrays;
import java.util.List;

/**
 * Runs one machine's part of a turn-based engine network game over a {@link LockstepTransport}: the turn batching of a {@link TurnSchedule}
 * on the shared session parts ({@link SessionRoster}, {@link HashExchange}, {@link DepartureLog}). The turns are in the engine format
 * ({@link CommandTurn}); an observer's turns carry no command.
 * <p>
 * {@link #runTick} runs the game's {@link Simulation} once {@link #prepareTick} lets the tick run. The simulation's inputs hand over the
 * commands of every participant, the local one included, at the tick of their turn step ({@link TurnSchedule#isTurnTick}). At every turn step
 * after the first the session records the shared state hash of the tick ({@link Simulation#computeSharedTickHash()}); each outgoing turn
 * carries the latest one, and every received hash is compared with this machine's state hash of its tick.
 * <p>
 * The session takes the transport's departures at every turn step and reports them with the tick about to run; the departure of a player goes
 * into the player's input of that tick ({@link DepartureCommandType}).
 * <p>
 * Determinism contract: what the inputs hand over at a tick depends only on the received turns; every machine runs the same commands
 * at the same tick, in the roster's execution order of the participants and each participant's submission order.
 */
public final class LockstepSession implements NetworkSession {
    /**
     * The number of this machine's state hashes kept for the check beyond the turns in transit.
     */
    private static final int HASH_HISTORY_MARGIN = 2;

    private static final @NotNull Logger LOGGER = Logger.of(LockstepSession.class);

    /**
     * Hands over the commands of the received turns at the tick of their turn step: the inputs of the session's simulation.
     */
    private final class TurnInputs implements TickInputs {
        /**
         * Hands over the commands of a tick at its command point, in their order: at a turn step, every received participant's commands in
         * execution order, each followed by the departure of the participant's player if it takes effect at the tick; otherwise none.
         *
         * @param game the game in its state before the tick's commands
         * @param tick the tick
         * @param sink the sink of the commands, which executes them
         * @throws IllegalStateException if the tick was not prepared ({@link LockstepSession#prepareTick})
         */
        @Override
        public void submitInputs(@NotNull Game game, int tick, @NotNull CommandSink sink) {
            LockstepSession session = LockstepSession.this;

            if (!session.prepared) {
                throw Exceptions.newIllegalStateException("Tick {0} of the lockstep session runs before its turns arrived.", tick);
            }

            for (int index = 0; index < session.receivedTurns.length; index++) {
                if (session.dueTurns[index]) {
                    session.receivedTurns[index].submitTo(sink);
                }

                Player player = session.roster.getParticipant(index).findPlayer();

                if (player != null && session.departures.isDepartureTick(index, tick)) {
                    sink.submit(player, DepartureCommandType.INSTANCE, DepartureCommand.INSTANCE);
                }
            }

            session.clearPrepared();
        }
    }

    private final @NotNull LockstepTransport transport;
    private final @NotNull CommandRegistry<? extends CommandType<?>> commands;
    private final @NotNull SessionRoster roster;
    private final @NotNull TurnSchedule schedule;
    private final @NotNull SessionRules rules;

    private final @NotNull CommandTurnWriter outgoing;
    private final @NotNull TurnExchange exchange;
    private final @NotNull HashExchange hashes;
    private final @NotNull Simulation simulation;
    private final @NotNull DepartureLog departures;
    private final @NotNull NetworkEvents events;

    private final @NotNull CommandTurn @NotNull [] receivedTurns;
    private final boolean @NotNull [] dueTurns;

    private boolean prepared;

    /**
     * Creates a {@link LockstepSession} instance of this machine's game before its first tick, with a new simulation of the game and the
     * session's inputs unwrapped ({@link SessionInputsWrapper#NONE}).
     *
     * @param game      the game of this machine
     * @param transport the transport of the session's participants
     * @param commands  the command types of the game by id, which decode the received turns
     * @param roster    the participants in the transport's execution order, the local one included
     * @param schedule  the turn timing
     * @param events    the events of the network game, which call the listeners of the desyncs and departures
     */
    public LockstepSession(@NotNull Game game,
                           @NotNull LockstepTransport transport,
                           @NotNull CommandRegistry<? extends CommandType<?>> commands,
                           @NotNull SessionRoster roster, @NotNull TurnSchedule schedule,
                           @NotNull NetworkEvents events) {
        this(new Simulation(game), SessionInputsWrapper.NONE, transport, commands, roster, schedule, events);
    }

    /**
     * Creates a {@link LockstepSession} instance over this machine's simulation before its first regular tick. The simulation was created
     * without inputs ({@link Simulation#Simulation(Game)}) and may have run the game's setup ticks; the session sets its inputs to the session's
     * inputs wrapped by the wrapper ({@link SessionInputsWrapper#wrap}).
     *
     * @param simulation the simulation of this machine's game, created without inputs
     * @param wrapper    the wrapper of the session's inputs into the inputs the simulation runs
     * @param transport  the transport of the session's participants
     * @param commands   the command types of the game by id, which decode the received turns
     * @param roster     the participants in the transport's execution order, the local one included
     * @param schedule   the turn timing
     * @param events     the events of the network game, which call the listeners of the desyncs and departures
     * @throws IllegalStateException if the simulation is bound to its inputs already or ran a regular tick
     */
    public LockstepSession(@NotNull Simulation simulation, @NotNull SessionInputsWrapper wrapper,
                           @NotNull LockstepTransport transport,
                           @NotNull CommandRegistry<? extends CommandType<?>> commands,
                           @NotNull SessionRoster roster, @NotNull TurnSchedule schedule,
                           @NotNull NetworkEvents events) {
        this.transport = transport;
        this.commands  = commands;
        this.roster    = roster;
        this.schedule  = schedule;
        this.rules     = SessionRules.turnBased(schedule);

        this.outgoing   = new CommandTurnWriter(roster.getLocal().findPlayer());
        this.exchange   = new TurnExchange(transport, this.outgoing);
        this.hashes     = new HashExchange(roster, this.rules.getHashSchedule(), schedule.getLatencyTurns() + HASH_HISTORY_MARGIN,
                                           this.outgoing, events);
        this.simulation = simulation;
        this.departures = new DepartureLog(roster, simulation, events);
        this.events     = events;

        this.receivedTurns = new CommandTurn[roster.getCount()];
        this.dueTurns      = new boolean[roster.getCount()];

        for (int index = 0; index < roster.getCount(); index++) {
            Participant participant = roster.getParticipant(index);

            this.receivedTurns[index] = new CommandTurn(participant.getPeer(), participant.findPlayer());
        }

        this.prepared = false;

        simulation.setInputs(wrapper.wrap(new TurnInputs()));

        simulation.addStatePart(() -> this.exchange.saveTurns(schedule.getLatencyTurns()));
        simulation.addStatePart(this.outgoing);
        simulation.addStatePart(this.hashes);
        simulation.addStatePart(() -> this::clearPrepared);
    }

    /**
     * @return the participants of the session in execution order, the local one included
     */
    @Override
    public @NotNull SessionRoster getRoster() {
        return this.roster;
    }

    /**
     * @return the turn-based rules of the session's schedule
     */
    @Override
    public @NotNull SessionRules getRules() {
        return this.rules;
    }

    /**
     * @return the turn timing
     */
    public @NotNull TurnSchedule getSchedule() {
        return this.schedule;
    }

    /**
     * @return the sink of the local player's commands: they go out with the next outgoing turn
     */
    @Override
    public @NotNull CommandSink getOutgoingSink() {
        return this.outgoing;
    }

    /**
     * @return the simulation of this machine's game, whose inputs hand over every participant's commands at their turn step
     */
    @Override
    public @NotNull Simulation getSimulation() {
        return this.simulation;
    }

    /**
     * @return the exchange of the state hashes, with the desync detection of the received ones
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
     * @return the transport's waiting state of the all-turns barrier, or {@code null} for a transport that never drops a participant
     */
    @Override
    public @Nullable WaitingState findWaitingState() {
        return this.transport.findWaitingState();
    }

    /**
     * @return the session's ticks, every one final as it runs, with the turn latency in ticks as its delay
     */
    @Override
    public @NotNull SessionStatistics getStatistics() {
        int tick = this.simulation.getTick();

        return new SessionStatistics(tick, tick, this.rules.getMaximumDelay(), InputMode.DELAY,
                                     0, 0, 0, 0,
                                     SessionStatistics.UNKNOWN, SessionStatistics.UNKNOWN, SessionStatistics.UNKNOWN);
    }

    /**
     * @return {@code true}: every tick of a turn-based session is final when it runs
     */
    @Override
    public boolean isSettled() {
        return true;
    }


    /**
     * Prepares the next tick: at a turn step, records the state hash of the tick, exchanges the turns ({@link TurnExchange}), reports the
     * transport's departures, decodes every received turn and checks its state hash. Preparing a prepared tick again does nothing.
     *
     * @return {@code true} if the tick may run, {@code false} otherwise (a participant's turn is missing)
     * @throws UncheckedIOException if a received turn is not a turn of the engine format with commands of the game
     */
    public boolean prepareTick() {
        if (this.prepared) {
            return true;
        }

        int tick = this.simulation.getTick();

        if (this.schedule.isTurnTick(tick)) {
            if (this.hashes.isHashTick(tick) && tick != this.hashes.getLatestTick()) {
                this.hashes.record(tick, this.simulation.computeSharedTickHash(), tick);
            }

            List<PeerTurn> turns = this.exchange.exchange(this.schedule.getLatencyTurns());
            List<PeerDeparture> taken = this.exchange.takeDepartures();

            for (int index = 0; index < taken.size(); index++) {
                PeerDeparture departure = taken.get(index);

                LOGGER.info("LOCKSTEP: {0} at tick {1}.", departure, tick);
                this.departures.take(departure, tick);
            }

            this.departures.notifyDue(tick);

            if (turns == null) {
                return false;
            }

            for (int index = 0; index < turns.size(); index++) {
                this.receiveTurn(turns.get(index), tick);
            }
        }

        this.prepared = true;

        return true;
    }

    /**
     * Runs the next tick of the simulation if it may run now.
     * <p>
     * Prepares the tick ({@link #prepareTick}), runs it through the simulation and confirms it.
     *
     * @return {@code true} if a new tick ran, {@code false} otherwise (a participant's turn is missing)
     * @throws UncheckedIOException  if a received turn is not a turn of the engine format with commands of the game
     * @throws IllegalStateException if the simulation's inputs did not hand over the session's inputs of the tick
     */
    @Override
    public boolean runTick() {
        if (!this.prepareTick()) {
            return false;
        }

        int tick = this.simulation.getTick();

        this.simulation.tick();

        if (this.prepared) {
            throw Exceptions.newIllegalStateException("The inputs of tick {0} of the lockstep session were not handed over.", tick);
        }

        this.simulation.confirm(this.simulation.getTick());

        return true;
    }

    /**
     * Saves the current state of the game and of everything the driver keeps beside it, between two ticks.
     * <p>
     * The state includes the turns in transit, the queued commands and the exchanged state hashes. Every participant must save at the same tick, and
     * every participant must restore at the same tick, before one of them runs the next one. The next tick runs once every turn sent before the
     * restore arrived. Otherwise the state hashes of the turns show a desync or the participants wait for each other. A state cannot be restored
     * after a participant departed.
     *
     * @return the created {@link SimulationState} instance
     * @throws IllegalStateException if the next tick is prepared, the game cannot snapshot, a tick failed, or the recorder saves no state
     */
    @Override
    public @NotNull SimulationState saveState() {
        if (this.prepared) {
            throw Exceptions.newIllegalStateException("The state of a game is saved between two ticks.");
        }

        return this.simulation.saveState();
    }

    /**
     * Brings the game up to date without running a new tick: a turn-based session has nothing to run again.
     *
     * @return {@code true}
     */
    @Override
    public boolean update() {
        return true;
    }

    /**
     * Leaves the session through its transport ({@link LockstepTransport#leave}).
     *
     * @param reason the departure reason, such as {@link DepartureReason#LEAVE}
     */
    @Override
    public void leave(@NotNull DepartureReason reason) {
        this.transport.leave(reason);
    }

    /**
     * Drops the overdue participants on a person's request ({@link LockstepTransport#dropWaitingPeers()}).
     */
    @Override
    public void dropWaitingPeers() {
        this.transport.dropWaitingPeers();
    }

    /**
     * Decodes one received turn into the participant's reusable turn for the tick's inputs and checks its state hash.
     */
    private void receiveTurn(@NotNull PeerTurn turn, int tick) {
        int index = this.roster.indexOf(turn.getPeer());

        if (index < 0) {
            throw Exceptions.newIllegalStateException("{0} sent a turn but takes no part in the session.", turn.getPeer());
        }

        CommandTurn decoded = this.receivedTurns[index];

        try {
            decoded.read(turn.getTurn(), this.commands);
        } catch (IOException exception) {
            throw Exceptions.newUncheckedIOException(exception, "The turn of {0} for tick {1} is refused before it runs: {2}",
                                                     turn.getPeer(), tick, exception.getMessage());
        }

        this.dueTurns[index] = true;
        this.checkHashTick(decoded, tick);
        this.hashes.check(decoded, tick);
    }

    /**
     * Reports a desync if the participant is not at the same turn step: the tick of its state hash lies after the tick about to run or before the
     * tick of an earlier received one.
     */
    private void checkHashTick(@NotNull CommandTurn turn, int tick) {
        if (!turn.hasStateHash()) {
            return;
        }

        int hashTick = turn.getHashTick();
        int previous = this.hashes.getReceivedTick(turn.getPeer());

        if (hashTick < previous || hashTick > tick && hashTick != previous) {
            this.hashes.getDesyncMonitor().report(SyncMismatch.ofNoLocalValue(turn.getPeer(), hashTick, turn.getStateHash()), tick);
        }
    }

    /**
     * Ends the preparation of a tick, after its inputs were handed over or the game went back to a saved state.
     */
    private void clearPrepared() {
        Arrays.fill(this.dueTurns, false);

        this.prepared = false;
    }
}
