/**
 * Defines the tick: the fixed simulation step and the parts of it the engine enforces.
 * <p>
 * A mod sets the ordered {@link org.fogofwarlabs.sc4j.engine.game.tick.TickPhase} list: phase objects and systems that are tick phases, each
 * listed by its key; a phase's {@link org.fogofwarlabs.sc4j.engine.game.tick.PhaseSchedule} names the tick kinds and the period it runs in. The
 * {@link org.fogofwarlabs.sc4j.engine.game.tick.TickRunner} runs a tick in this order, driven by the game's
 * {@link org.fogofwarlabs.sc4j.engine.simulation.Simulation}:
 * <ol>
 *     <li>The random generator becomes active.</li>
 *     <li>The command application point: the simulation applies the commands of its {@link org.fogofwarlabs.sc4j.engine.simulation.TickInputs} due at
 *     this tick, the only external input of the simulation.</li>
 *     <li>If the tick is not paused, the game time of the {@link org.fogofwarlabs.sc4j.engine.game.tick.GameClock} advances, the running phases
 *     whose period is due at the game time run in list order and the dying units whose release time is reached free their slots. A tick is
 *     paused when the game is paused or its driver holds the tick ({@link org.fogofwarlabs.sc4j.engine.game.tick.GameClock#holdTick()}); then
 *     only the phases that run while paused run.</li>
 *     <li>The tick number of the clock advances.</li>
 *     <li>The random generator becomes inactive, also when a phase throws.</li>
 * </ol>
 * The state hash of tick {@code n} is the game's state hash between ticks, before tick {@code n}'s commands, with the clock at tick {@code n}
 * ({@link org.fogofwarlabs.sc4j.engine.game.Game#computeStateHash()}, {@link org.fogofwarlabs.sc4j.engine.simulation.Simulation#computeTickHash()}).
 * The random generator's active flag is not part of it.
 * <p>
 * Setup ticks run the setup phases inside an active random range without commands, clock or hash.
 */
package org.fogofwarlabs.sc4j.engine.game.tick;
