package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.SimulationDriver;
import org.jetbrains.annotations.NotNull;

/**
 * Runs one machine's part of a network game in the engine turn format: a session is bound to this machine's game when it is created and runs
 * the game's {@link Simulation} with every participant's commands as its inputs, as its {@link SimulationDriver}, and tells a client how the
 * game stands as its {@link SessionStatus}. The engine's sessions are the turn-based
 * {@link org.fogofwarlabs.sc4j.engine.lockstep.LockstepSession} and the tick-stamped {@link org.fogofwarlabs.sc4j.engine.rollback.RollbackSession},
 * as their {@link SessionRules} name them; a game may implement its own and create it in its network game's factory. A client drives every
 * session the same way: it submits the local player's commands to {@link #getOutgoingSink()}, calls {@link #runTick} at its game speed and
 * {@link #update} while it runs no tick (the end of a game, a pause) until the session {@link #isSettled()}. The waiting state
 * ({@link #getWaitingState()}) tells a client whom the session awaits, and {@link #dropWaitingPeers()} drops the overdue participants on a
 * person's request.
 * <p>
 * Determinism contract: every machine runs the same commands at the same tick, in the roster's execution order of the participants and each
 * participant's submission order.
 */
public interface NetworkSession extends SimulationDriver, SessionStatus {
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
     * Brings the game up to date without running a new tick: takes what arrived and runs again what a rollback needs, within the session's
     * budget.
     *
     * @return {@code true} if the game reached its present, {@code false} if the session left or more work follows at the next call
     */
    boolean update();
}
