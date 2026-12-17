/**
 * Defines the {@link org.fogofwarlabs.sc4j.engine.simulation.Simulation}, which runs the ticks of one game with the commands of its
 * {@link org.fogofwarlabs.sc4j.engine.simulation.TickInputs}. Its {@link org.fogofwarlabs.sc4j.engine.simulation.TickListener}s hear every
 * setup tick, tick and restore, its {@link org.fogofwarlabs.sc4j.engine.simulation.TickRecorder} hears each tick once at its command point,
 * its {@link org.fogofwarlabs.sc4j.engine.simulation.HashSchedule} selects the ticks of periodic state hashes, and its
 * {@link org.fogofwarlabs.sc4j.engine.simulation.TickEffects} journal plays the effects of the ticks outside the ticks.
 * <p>
 * A {@link org.fogofwarlabs.sc4j.engine.simulation.SimulationDriver} decides when a tick runs and supplies its inputs.
 */
package org.fogofwarlabs.sc4j.engine.simulation;
