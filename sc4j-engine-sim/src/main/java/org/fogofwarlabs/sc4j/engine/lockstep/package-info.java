/**
 * Defines the lockstep core: the participants' peers of a session ({@link org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer}), the transport
 * of their turns with its all-turns barrier ({@link org.fogofwarlabs.sc4j.engine.lockstep.LockstepTransport}), the turn exchange that keeps the
 * latency's turns in transit ({@link org.fogofwarlabs.sc4j.engine.lockstep.TurnExchange}), desync detection
 * ({@link org.fogofwarlabs.sc4j.engine.lockstep.DesyncMonitor}, {@link org.fogofwarlabs.sc4j.engine.lockstep.StateHashCheck}), departures
 * ({@link org.fogofwarlabs.sc4j.engine.lockstep.PeerDeparture}, {@link org.fogofwarlabs.sc4j.engine.lockstep.DepartureReason}), the waiting
 * state of the barrier ({@link org.fogofwarlabs.sc4j.engine.lockstep.WaitingState}, the standard
 * {@link org.fogofwarlabs.sc4j.engine.lockstep.WaitingPeers}, a {@link org.fogofwarlabs.sc4j.engine.lockstep.WaitPolicy} that may hold its
 * countdown, the {@link org.fogofwarlabs.sc4j.engine.lockstep.ConnectionState} of each awaited participant), the engine turn format
 * ({@link org.fogofwarlabs.sc4j.engine.lockstep.CommandTurn}, {@link org.fogofwarlabs.sc4j.engine.lockstep.CommandTurnWriter}) and the
 * in-memory transport. The turn-based {@link org.fogofwarlabs.sc4j.engine.lockstep.LockstepSession} adds only turn batching
 * ({@link org.fogofwarlabs.sc4j.engine.lockstep.TurnSchedule}) to the shared session parts of {@code org.fogofwarlabs.sc4j.engine.session}.
 * <p>
 * The barrier of one machine is independent of how the turns travel ({@link org.fogofwarlabs.sc4j.engine.lockstep.TurnBarrier}): it holds
 * every participant's turns ({@link org.fogofwarlabs.sc4j.engine.lockstep.TurnLog}), takes departure notices, drops an awaited participant and
 * agrees its last turn with the others ({@link org.fogofwarlabs.sc4j.engine.lockstep.DropReport}); a transport carries the turns, the notices,
 * the drop reports and the relays ({@link org.fogofwarlabs.sc4j.engine.lockstep.DropMessenger}). The in-memory network and the engine's
 * datagram transport run the same barrier, so departures, waiting and drops behave the same on both.
 * <p>
 * A game with its own turn protocol uses the transport, the barrier, the exchange and the monitor with its own turn format and sync check; a
 * transport with its own waiting rule implements the waiting state and takes the game's policy; the engine session gives a game without them a
 * complete lockstep game.
 */
package org.fogofwarlabs.sc4j.engine.lockstep;
