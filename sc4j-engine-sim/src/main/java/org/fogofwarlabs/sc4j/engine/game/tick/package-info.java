/**
 * Defines the tick: the fixed simulation step and the parts of it the engine enforces.
 * <p>
 * A mod sets the ordered {@link org.fogofwarlabs.sc4j.engine.game.tick.TickPhase} list: phase objects and the systems whose interface is a tick phase
 * (orders, production, research, construction, movement, collision, projectiles, visibility, triggers, computer players), each listed by its key
 * without knowing the implementation; a phase's {@link org.fogofwarlabs.sc4j.engine.game.tick.PhaseSchedule} names the tick kinds and the period it
 * runs in. The {@link org.fogofwarlabs.sc4j.engine.game.tick.TickRunner} runs it inside the engine tick skeleton, driven by the game's
 * {@link org.fogofwarlabs.sc4j.engine.simulation.Simulation}:
 * <ol>
 *     <li>The random generator becomes active.</li>
 *     <li>The command application point: the simulation applies the commands of its {@link org.fogofwarlabs.sc4j.engine.simulation.TickInputs} due at
 *     this tick, the only external input of the simulation.</li>
 *     <li>If the game is not paused, the game time of the {@link org.fogofwarlabs.sc4j.engine.game.tick.GameClock} advances and the running phases
 *     whose period is due at the game time run in list order; if it is paused, only the phases that run while paused run.</li>
 *     <li>The tick number of the clock advances.</li>
 *     <li>The random generator becomes inactive, also when a phase throws.</li>
 * </ol>
 * The state hash of tick {@code n} is the game's state hash between ticks, before tick {@code n}'s commands, with the clock at tick {@code n}
 * ({@link org.fogofwarlabs.sc4j.engine.game.Game#computeStateHash()}, {@link org.fogofwarlabs.sc4j.engine.simulation.Simulation#computeTickHash()});
 * the state snapshots use it, and the network sessions and the replay checkpoints use its shared form, without the parts whose state follows
 * the local machine ({@link org.fogofwarlabs.sc4j.engine.game.Game#computeSharedStateHash()}). The random generator's active flag is not part
 * of it.
 * <p>
 * Setup ticks run the setup phases inside an active random range without commands, clock or hash, for worlds that settle before the first tick.
 */
package org.fogofwarlabs.sc4j.engine.game.tick;
