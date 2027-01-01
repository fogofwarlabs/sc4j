package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.SimulationDriver;
import org.jetbrains.annotations.NotNull;

/**
 * Runs one machine's part of a network game: drives the game's {@link Simulation} with every participant's commands as its
 * {@link SimulationDriver} and reports the game's {@link SessionStatus}. The engine's sessions are
 * {@link org.fogofwarlabs.sc4j.engine.lockstep.LockstepSession} and {@link org.fogofwarlabs.sc4j.engine.rollback.RollbackSession}.
 * <p>
 * A client submits the local player's commands to {@link #getOutgoingSink()}, calls {@link #runTick} at its game speed and {@link #update}
 * while it runs no tick until the session {@link #isSettled()}.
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
     * @return the events of the network game, whose listeners the session calls for each desync it detects and each departure it takes from its transport
     */
    @NotNull NetworkEvents getEvents();


    /**
     * Brings the game up to date without running a new tick: takes the arrived inputs and runs the rollback ticks within the session's budget.
     *
     * @return {@code true} if the game reached its present, {@code false} if the session left or more work follows at the next call
     */
    boolean update();
}
