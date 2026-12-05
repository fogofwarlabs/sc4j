/**
 * Defines the network-free timeline of a game: a {@link org.fogofwarlabs.sc4j.engine.timeline.Timeline} runs a game's ticks through its
 * {@link org.fogofwarlabs.sc4j.engine.simulation.Simulation} with each tick's {@link org.fogofwarlabs.sc4j.engine.simulation.TickInputs},
 * captures state snapshots before the ticks whose inputs may still change, rewinds to a tick, runs the ticks after replaced inputs again within
 * a budget, releases what confirmed ticks no longer need and thins the older snapshots past a byte limit, and measures its work and the bytes
 * it keeps in its {@link org.fogofwarlabs.sc4j.engine.timeline.TimelineCosts}. A rollback session, a replay seek or any other driver that
 * rewinds a game uses it; the effects of ticks that may run again go through the simulation's
 * {@link org.fogofwarlabs.sc4j.engine.simulation.TickEffects} journal.
 */
package org.fogofwarlabs.sc4j.engine.timeline;
