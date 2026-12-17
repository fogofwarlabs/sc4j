/**
 * Runs the animations of the visual components. {@link org.fogofwarlabs.sc4j.engine.animation.system.VisualState} is the visual component of
 * one entity kind, stored in the pool columns that {@link org.fogofwarlabs.sc4j.engine.animation.system.VisualColumns} names. An
 * {@link org.fogofwarlabs.sc4j.engine.animation.system.AnimationInterpreter} runs the programs on it; the engine default is
 * {@link org.fogofwarlabs.sc4j.engine.animation.system.AnimationRunner}. {@link org.fogofwarlabs.sc4j.engine.animation.system.AnimationSystem},
 * with its engine default {@link org.fogofwarlabs.sc4j.engine.animation.system.StandardAnimationSystem}, animates the kinds its
 * {@link org.fogofwarlabs.sc4j.engine.animation.system.VisualBinding}s name, such as the units
 * ({@link org.fogofwarlabs.sc4j.engine.animation.system.UnitVisualBinding}) and the projectiles
 * ({@link org.fogofwarlabs.sc4j.engine.animation.system.ProjectileVisualBinding}).
 * <p>
 * Running is part of the simulation: it allocates nothing, iterates in pool order and draws random values only from the game's random generator.
 */
package org.fogofwarlabs.sc4j.engine.animation.system;
