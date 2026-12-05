/**
 * Runs the animations of the visual components: {@link org.fogofwarlabs.sc4j.engine.animation.system.VisualState} is the visual component
 * of one entity kind (the visual type and frame each entity shows and its running animation, columns of the kind's pool that
 * {@link org.fogofwarlabs.sc4j.engine.animation.system.VisualColumns} names), an
 * {@link org.fogofwarlabs.sc4j.engine.animation.system.AnimationInterpreter} runs the programs on it (the engine default
 * {@link org.fogofwarlabs.sc4j.engine.animation.system.AnimationRunner} executes the instructions of the animation library with reused
 * contexts, {@link org.fogofwarlabs.sc4j.engine.animation.system.ContextStack}), and
 * {@link org.fogofwarlabs.sc4j.engine.animation.system.AnimationSystem} with its engine default
 * {@link org.fogofwarlabs.sc4j.engine.animation.system.StandardAnimationSystem} animates the kinds its
 * {@link org.fogofwarlabs.sc4j.engine.animation.system.VisualBinding}s name: the units
 * ({@link org.fogofwarlabs.sc4j.engine.animation.system.UnitVisualBinding}) and the projectiles
 * ({@link org.fogofwarlabs.sc4j.engine.animation.system.ProjectileVisualBinding}) of the engine, and any kind of a game.
 * <p>
 * A game whose animated entities follow rules of their own, such as an overlay hierarchy of sprites and images, binds its own kinds with
 * bindings that leave the animation to it and keep the columns until it initializes a slot, runs its own programs on the same columns through
 * its own interpreter, or keeps its own system over {@code VisualState} and updates the entities in its own order.
 * <p>
 * Running is part of the simulation: it allocates nothing, iterates in pool order and draws random values only through the game generator.
 */
package org.fogofwarlabs.sc4j.engine.animation.system;
