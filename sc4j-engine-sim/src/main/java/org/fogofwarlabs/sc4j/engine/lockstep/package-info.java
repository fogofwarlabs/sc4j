/**
 * Defines the lockstep core: the participants of a session ({@link org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer}), the transport of
 * their turns with its all-turns barrier ({@link org.fogofwarlabs.sc4j.engine.lockstep.LockstepTransport},
 * {@link org.fogofwarlabs.sc4j.engine.lockstep.TurnBarrier}), the turn exchange ({@link org.fogofwarlabs.sc4j.engine.lockstep.TurnExchange}),
 * desync detection ({@link org.fogofwarlabs.sc4j.engine.lockstep.DesyncMonitor}, {@link org.fogofwarlabs.sc4j.engine.lockstep.StateHashCheck}),
 * departures ({@link org.fogofwarlabs.sc4j.engine.lockstep.PeerDeparture}), the waiting state of the barrier
 * ({@link org.fogofwarlabs.sc4j.engine.lockstep.WaitingState}, {@link org.fogofwarlabs.sc4j.engine.lockstep.WaitingPeers}), the engine turn
 * format ({@link org.fogofwarlabs.sc4j.engine.lockstep.CommandTurn}, {@link org.fogofwarlabs.sc4j.engine.lockstep.CommandTurnWriter}) and the
 * in-memory transport ({@link org.fogofwarlabs.sc4j.engine.lockstep.InMemoryLockstepNetwork}).
 * <p>
 * The turn-based {@link org.fogofwarlabs.sc4j.engine.lockstep.LockstepSession} adds turn batching
 * ({@link org.fogofwarlabs.sc4j.engine.lockstep.TurnSchedule}) to the shared session parts of {@code org.fogofwarlabs.sc4j.engine.session}.
 * A game with its own turn protocol uses the transport, the barrier, the exchange and the monitor with its own turn format and sync check.
 */
package org.fogofwarlabs.sc4j.engine.lockstep;
