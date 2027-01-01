/**
 * Defines the headless game session and the shared parts of the network sessions.
 * <p>
 * A {@link org.fogofwarlabs.sc4j.engine.session.GameSession} holds one game this machine runs (local, replay or network) with its simulation,
 * tick driver, local player and command sink. The {@link org.fogofwarlabs.sc4j.engine.session.SessionFactory} creates sessions, the
 * {@link org.fogofwarlabs.sc4j.engine.session.SimulationPacer} paces their ticks in real time, and a
 * {@link org.fogofwarlabs.sc4j.engine.session.ReplayPlayer} plays, pauses, speeds and seeks a replay. A
 * {@link org.fogofwarlabs.sc4j.engine.session.TickWatch} reports a tick of the shown game that does not return and requests its end after the time
 * limit of the {@link org.fogofwarlabs.sc4j.engine.session.SimulationControl}, if there is one.
 * <p>
 * The code that runs a game shows it on a {@link org.fogofwarlabs.sc4j.engine.session.GameStage}, which detects how the game ended
 * ({@link org.fogofwarlabs.sc4j.engine.session.SimulationEnd}) and calls the {@link org.fogofwarlabs.sc4j.engine.session.GameStageListener}s. A
 * {@link org.fogofwarlabs.sc4j.engine.session.SimulationControl} holds the game of a stage and the client time and runs a requested number of ticks
 * ({@link org.fogofwarlabs.sc4j.engine.session.SimulationAdvance}).
 * <p>
 * A {@link org.fogofwarlabs.sc4j.engine.session.NetworkSession} runs one machine's part of a network game under its
 * {@link org.fogofwarlabs.sc4j.engine.session.SessionRules} and reports its {@link org.fogofwarlabs.sc4j.engine.session.SessionStatus}. The
 * engine's sessions share the participants ({@link org.fogofwarlabs.sc4j.engine.session.SessionRoster}), the state hash exchange
 * ({@link org.fogofwarlabs.sc4j.engine.session.HashExchange}) and the departures ({@link org.fogofwarlabs.sc4j.engine.session.DepartureLog}).
 * The {@link org.fogofwarlabs.sc4j.engine.session.NetworkEvents} of a network game call the listeners of its desyncs and departures.
 * A tick-stamped session runs over a {@link org.fogofwarlabs.sc4j.engine.session.TickInputTransport}.
 */
package org.fogofwarlabs.sc4j.engine.session;
