package org.fogofwarlabs.sc4j.engine.lockstep;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.session.*;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.TickInputs;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Arrays;
import java.util.List;

/**
 * Runs one machine's part of a turn-based engine network game over a {@link LockstepTransport}: the turn batching of a {@link TurnSchedule}
 * (a turn step every few ticks, a latency of turns in transit, the all-turns barrier) on the shared session parts, the participants'
 * {@link SessionRoster}, the state {@link HashExchange} and the {@link DepartureLog}. The turns are in the engine format ({@link CommandTurn});
 * an observer's turns carry no command.
 * <p>
 * The client submits the local player's commands to {@link #getOutgoingSink()} and calls {@link #runTick}, which runs the game's
 * {@link Simulation} once {@link #prepareTick} let the tick run; the simulation's inputs are the session's, which hand over the commands of
 * every participant, the local one included, at the tick their turn step runs. A turn step is a tick whose number is a multiple of the turn's
 * ticks ({@link TurnSchedule#isTurnTick}). At every turn step after the first the session records the shared state hash of the tick
 * ({@link Simulation#computeSharedTickHash()}); each outgoing turn carries the latest one, and every received hash is compared with the local
 * hash of its tick.
 * <p>
 * The session takes the transport's departures at every turn step and reports them with the tick about to run; the transport's waiting state
 * ({@link #getWaitingState()}) tells a client whom the barrier awaits, and a person may drop the overdue participants
 * ({@link #dropWaitingPeers()}).
 * <p>
 * The session runs on the game's own simulation and tick loop when it is created over them: the {@link SessionInputsWrapper} wraps the
 * session's inputs into the inputs the simulation runs, and a game whose tick has phases of its own around the command point runs them there.
 * <p>
 * Determinism contract: what the inputs hand over at a tick depends only on the received turns; every machine runs the same commands
 * at the same tick, in the roster's execution order of the participants and each participant's submission order.
 */
public final class LockstepSession implements NetworkSession {
    /**
     * The local state hashes kept for the check beyond the turns in transit.
     */
    private static final int HASH_HISTORY_MARGIN = 2;

    private static final @NotNull Logger LOGGER = Logger.of(LockstepSession.class);

    /**
     * Hands over the commands of the received turns at the tick of their turn step: the inputs of the session's simulation.
     */
    private final class TurnInputs implements TickInputs {
        /**
         * Hands over the commands of a tick at its command point, in their order: at a turn step, every received participant's commands in
         * execution order; otherwise none.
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
            }

            Arrays.fill(session.dueTurns, false);
            session.prepared = false;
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

    private final @NotNull CommandTurn @NotNull [] receivedTurns;
    private final boolean @NotNull [] dueTurns;

    private int hashedTick;
    private boolean prepared;

    /**
     * Creates a {@link LockstepSession} instance of this machine's game before its first tick: the session creates the game's simulation and runs
     * the session's inputs as they are ({@link SessionInputsWrapper#NONE}).
     *
     * @param game              the game of this machine
     * @param transport         the transport of the session's participants
     * @param commands          the command types of the game by id, which decode the received turns
     * @param roster            the participants in the transport's execution order, the local one included
     * @param schedule          the turn timing
     * @param desyncListener    the receiver of detected desyncs, or {@code null} to only count them
     * @param departureListener the receiver of the transport's departures, or {@code null} to only keep them ({@link #getDepartures()})
     */
    public LockstepSession(@NotNull Game game,
                           @NotNull LockstepTransport transport,
                           @NotNull CommandRegistry<? extends CommandType<?>> commands,
                           @NotNull SessionRoster roster, @NotNull TurnSchedule schedule,
                           @Nullable DesyncListener desyncListener, @Nullable PeerDepartureListener departureListener) {
        this(new Simulation(game), SessionInputsWrapper.NONE, transport, commands, roster, schedule, desyncListener, departureListener);
    }

    /**
     * Creates a {@link LockstepSession} instance over this machine's simulation before its first regular tick: the simulation was created
     * without inputs ({@link Simulation#Simulation(Game)}) and may have run the game's setup ticks. The session binds the simulation's inputs to
     * the session's inputs wrapped once by the wrapper ({@link SessionInputsWrapper#wrap}). The simulation's tick listeners and recorder stay.
     *
     * @param simulation        the simulation of this machine's game, created without inputs
     * @param wrapper           the wrapper of the session's inputs into the inputs the simulation runs
     * @param transport         the transport of the session's participants
     * @param commands          the command types of the game by id, which decode the received turns
     * @param roster            the participants in the transport's execution order, the local one included
     * @param schedule          the turn timing
     * @param desyncListener    the receiver of detected desyncs, or {@code null} to only count them
     * @param departureListener the receiver of the transport's departures, or {@code null} to only keep them ({@link #getDepartures()})
     * @throws IllegalStateException if the simulation is bound to its inputs already or ran a regular tick
     */
    public LockstepSession(@NotNull Simulation simulation, @NotNull SessionInputsWrapper wrapper,
                           @NotNull LockstepTransport transport,
                           @NotNull CommandRegistry<? extends CommandType<?>> commands,
                           @NotNull SessionRoster roster, @NotNull TurnSchedule schedule,
                           @Nullable DesyncListener desyncListener, @Nullable PeerDepartureListener departureListener) {
        this.transport = transport;
        this.commands  = commands;
        this.roster    = roster;
        this.schedule  = schedule;
        this.rules     = SessionRules.turnBased(schedule);

        this.outgoing   = new CommandTurnWriter(roster.getLocal().getPlayer());
        this.exchange   = new TurnExchange(transport, this.outgoing);
        this.hashes     = new HashExchange(roster, this.rules.getHashSchedule(), schedule.getLatencyTurns() + HASH_HISTORY_MARGIN, this.outgoing,
                                           desyncListener);
        this.simulation = simulation;
        this.departures = new DepartureLog(roster, simulation, departureListener);

        this.receivedTurns = new CommandTurn[roster.getCount()];
        this.dueTurns      = new boolean[roster.getCount()];

        for (int index = 0; index < roster.getCount(); index++) {
            Participant participant = roster.getParticipant(index);

            this.receivedTurns[index] = new CommandTurn(participant.getPeer(), participant.getPlayer());
        }

        this.hashedTick = 0;
        this.prepared   = false;

        simulation.setInputs(wrapper.wrap(new TurnInputs()));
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
     * @return the sink of the local player's commands: they go out with the next turn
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
     * @return the departures the session took from its transport so far, in their order
     */
    @Override
    public @NotNull List<@NotNull PeerDeparture> getDepartures() {
        return this.departures.getDepartures();
    }

    /**
     * @return the transport's waiting state of the all-turns barrier, or {@code null} for a transport that never drops a participant
     */
    @Override
    public @Nullable WaitingState getWaitingState() {
        return this.transport.getWaitingState();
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
     * Prepares the next tick: at a turn step, records the state hash of the tick (after the first step), exchanges the turns over the transport
     * ({@link TurnExchange}) with the latest hash, reports the transport's departures with the tick, decodes every received turn for the
     * session's inputs and checks its state hash. The tick runs only after this returns {@code true}; while a participant's turn is missing it
     * returns {@code false} and the client calls it again later. Preparing a prepared tick again does nothing.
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
            if (this.hashes.isHashTick(tick) && tick != this.hashedTick) {
                this.hashes.record(tick, this.simulation.computeSharedTickHash(), tick);
                this.hashedTick = tick;
            }

            List<PeerTurn> turns = this.exchange.exchange(this.schedule.getLatencyTurns());
            List<PeerDeparture> taken = this.transport.takeDepartures();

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
     * Runs the next tick of the game if it may run now: prepares it ({@link #prepareTick}), runs it through the simulation and confirms it, as
     * a lockstep tick never runs again.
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
     * Brings the game up to date without running a new tick: a turn-based session has nothing to run again.
     *
     * @return {@code true}
     */
    @Override
    public boolean update() {
        return true;
    }

    /**
     * Leaves the session through the transport ({@link LockstepTransport#leave}).
     *
     * @param reason the departure reason
     */
    @Override
    public void leave(@NotNull DepartureReason reason) {
        this.transport.leave(reason);
    }

    /**
     * Drops the overdue participants on a person's request ({@link LockstepTransport#dropWaitingPeers}).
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
        this.hashes.check(decoded, tick);
    }
}
