/**
 * Defines the headless game session and the shared parts of the network sessions.
 * <p>
 * A {@link org.fogofwarlabs.sc4j.engine.session.GameSession} holds one game this machine runs (local, replay or network) with its simulation,
 * the driver of its ticks, the local player and the sink of the local player's commands; the
 * {@link org.fogofwarlabs.sc4j.engine.session.SessionFactory} creates it from a created game or around a game's own driver, and the
 * {@link org.fogofwarlabs.sc4j.engine.session.SimulationPacer} paces its ticks in real time at the current tick rate of its game's clock
 * ({@link org.fogofwarlabs.sc4j.engine.game.tick.GameClock#getTickRate()}) or one the client sets, and a speed, keeping the owed time its game's
 * schedule asks for ({@link org.fogofwarlabs.sc4j.engine.session.OwedTimePolicy}), or runs them unpaced. A
 * {@link org.fogofwarlabs.sc4j.engine.session.ReplayPlayer} drives a replay up to its {@link org.fogofwarlabs.sc4j.engine.session.ReplayEnd}: play,
 * pause (no ticks or paused ticks), speed and seek to any tick over a {@link org.fogofwarlabs.sc4j.engine.timeline.Timeline}, or for a game that
 * cannot snapshot by a restart from a new {@link org.fogofwarlabs.sc4j.engine.session.ReplayStart}, or seek forward only and record every tick
 * ({@link org.fogofwarlabs.sc4j.engine.session.ReplayPlayer#FORWARD_ONLY}). A client shows a session on top; a headless run, a server or a test uses
 * it alone. A {@link org.fogofwarlabs.sc4j.engine.session.SimulationWatchdog} reports a tick that does not return.
 * <p>
 * A {@link org.fogofwarlabs.sc4j.engine.session.NetworkSession} runs one machine's part of a network game; the engine's sessions run under
 * their {@link org.fogofwarlabs.sc4j.engine.session.SessionRules} ({@link org.fogofwarlabs.sc4j.engine.session.SessionKind}), and a game may
 * implement its own. Every session is driven the same way and tells a client how the game stands as its
 * {@link org.fogofwarlabs.sc4j.engine.session.SessionStatus} (participants, departures, waiting state,
 * {@link org.fogofwarlabs.sc4j.engine.session.SessionStatistics}), which a game with its own network driver implements too. A
 * {@link org.fogofwarlabs.sc4j.engine.session.SessionInputsWrapper} runs a session's inputs inside a game's own tick loop. The engine's sessions
 * compose the same parts: the
 * participants ({@link org.fogofwarlabs.sc4j.engine.session.SessionRoster}, {@link org.fogofwarlabs.sc4j.engine.session.Participant}), the
 * state hash exchange ({@link org.fogofwarlabs.sc4j.engine.session.HashExchange}) and the departures
 * ({@link org.fogofwarlabs.sc4j.engine.session.DepartureLog}). A tick-stamped session runs over a
 * {@link org.fogofwarlabs.sc4j.engine.session.TickInputTransport}, whose optional
 * {@link org.fogofwarlabs.sc4j.engine.session.PeerTiming} reports the other participants' ticks and round trip times.
 */
package org.fogofwarlabs.sc4j.engine.session;
