package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.lockstep.PeerDeparture;
import org.fogofwarlabs.sc4j.engine.lockstep.WaitingPeers;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.SimulationDriver;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Runs one machine's part of an engine network game: the turn-based {@link org.fogofwarlabs.sc4j.engine.lockstep.LockstepSession} or the
 * tick-stamped {@link org.fogofwarlabs.sc4j.engine.rollback.RollbackSession}, as its {@link SessionRules} name. A session is bound to this
 * machine's game when it is created and runs the game's {@link Simulation} with every participant's commands as its inputs, as its
 * {@link SimulationDriver}. A client drives every kind the same way: it submits the local player's commands to {@link #getOutgoingSink()},
 * calls {@link #runTick} at its game speed and {@link #update} while it runs no tick (the end of a game, a pause) until the session
 * {@link #isSettled()}. The waiting state ({@link #getWaitingPeers()}) tells a client whom the session awaits, and
 * {@link #dropWaitingPeers()} drops the overdue participants on a person's request.
 * <p>
 * Determinism contract: every machine runs the same commands at the same tick, in the roster's execution order of the participants and each
 * participant's submission order.
 */
public interface NetworkSession extends SimulationDriver {
    /**
     * @return the participants of the session in execution order, the local one included
     */
    @NotNull SessionRoster getRoster();

    /**
     * @return the rules of the session, the same on every machine
     */
    @NotNull SessionRules getRules();

    /**
     * @return the sink of the local player's commands: they go out with the next outgoing turn
     */
    @NotNull CommandSink getOutgoingSink();

    /**
     * @return the exchange of the state hashes, with the desync detection of the received ones
     */
    @NotNull HashExchange getHashExchange();

    /**
     * @return the departures the session took from its transport so far, in their order
     */
    @NotNull List<@NotNull PeerDeparture> getDepartures();

    /**
     * @return the transport's waiting state of the session, or {@code null} for a transport that never drops a participant
     */
    @Nullable WaitingPeers getWaitingPeers();

    /**
     * @return what the session counted and measured so far
     */
    @NotNull SessionStatistics getStatistics();

    /**
     * @return {@code true} if every tick that ran is final and ran with its final inputs, {@code false} otherwise
     */
    boolean isSettled();


    /**
     * Brings the game up to date without running a new tick: takes what arrived and runs again what a rollback needs, within the session's
     * budget.
     *
     * @return {@code true} if the game reached its present, {@code false} if the session left or more work follows at the next call
     */
    boolean update();

    /**
     * Leaves the session through its transport.
     *
     * @param reason the departure reason, the session's own code
     */
    void leave(int reason);

    /**
     * Drops the overdue participants on a person's request.
     */
    void dropWaitingPeers();
}
