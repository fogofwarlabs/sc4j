/**
 * Defines the one driver of every game: the {@link org.fogofwarlabs.sc4j.engine.simulation.Simulation}, bound to one game, runs its ticks with
 * the commands of its {@link org.fogofwarlabs.sc4j.engine.simulation.TickInputs} (several in a fixed order through
 * {@link org.fogofwarlabs.sc4j.engine.simulation.CompositeTickInputs}; the local person's through
 * {@link org.fogofwarlabs.sc4j.engine.simulation.LocalInputs}), the only way commands reach a tick; a game whose inputs exist only after
 * its setup ticks runs those through the same simulation and binds its inputs before the first regular tick. Its
 * {@link org.fogofwarlabs.sc4j.engine.simulation.TickListener}s hear every setup tick, tick and restore, its
 * {@link org.fogofwarlabs.sc4j.engine.simulation.TickRecorder} hears each tick once at its command point, its
 * {@link org.fogofwarlabs.sc4j.engine.simulation.HashSchedule} says which ticks give a periodic state hash
 * ({@link org.fogofwarlabs.sc4j.engine.simulation.TickHashListener}), and its
 * {@link org.fogofwarlabs.sc4j.engine.simulation.TickEffects} journal keeps the effects of the ticks that may run again and plays them at the
 * client's play step, outside the ticks.
 * <p>
 * Local play, headless runs, network sessions, rollback timelines and replay players are
 * {@link org.fogofwarlabs.sc4j.engine.simulation.SimulationDriver}s on top: they decide when a tick runs and supply its inputs; none runs the
 * tick runner or builds its own loop around it.
 */
package org.fogofwarlabs.sc4j.engine.simulation;
