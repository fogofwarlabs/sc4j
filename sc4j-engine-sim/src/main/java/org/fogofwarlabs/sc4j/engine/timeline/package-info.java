/**
 * Defines the {@link org.fogofwarlabs.sc4j.engine.timeline.Timeline}, which runs a game's ticks through its
 * {@link org.fogofwarlabs.sc4j.engine.simulation.Simulation}, captures state snapshots before the ticks whose inputs may still change, and
 * rewinds and runs ticks again. Its work and kept bytes are measured in {@link org.fogofwarlabs.sc4j.engine.timeline.TimelineCosts}.
 */
package org.fogofwarlabs.sc4j.engine.timeline;
