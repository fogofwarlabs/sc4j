/**
 * Defines the animation model: an {@link org.fogofwarlabs.sc4j.engine.animation.AnimationLibrary} holds the
 * {@link org.fogofwarlabs.sc4j.engine.animation.AnimationSet} that each visual type names, which names the entry of an
 * {@link org.fogofwarlabs.sc4j.engine.animation.AnimationProgram} for each {@link org.fogofwarlabs.sc4j.engine.content.type.AnimationKind}
 * (idle, walk, attack, ...). A program is a flat array of {@link org.fogofwarlabs.sc4j.engine.animation.AnimationInstruction} objects with its
 * labels resolved to positions.
 * <p>
 * The model is immutable and created once, when the resources are loaded; every game shares it. The running state of each animated entity
 * (its visual type and frame, program, position, wait timer, call stack) is not part of the model: it is the visual component of the entity,
 * columns of its pool that the animation system declares ({@code animation.system.VisualState}), and an instruction reaches it only through
 * its {@link org.fogofwarlabs.sc4j.engine.animation.AnimationContext}: the {@link org.fogofwarlabs.sc4j.engine.animation.Animated} entity
 * and its {@link org.fogofwarlabs.sc4j.engine.animation.CallStack}.
 * <p>
 * The instruction set and the effects are open. The engine instructions are in {@code animation.instruction} and the engine effect services in
 * {@code animation.effect}; a game adds its own instructions by extending {@link org.fogofwarlabs.sc4j.engine.animation.AnimationInstruction} (and
 * implementing {@link org.fogofwarlabs.sc4j.engine.animation.BranchInstruction} for one that continues at a fixed position) and its own effects by
 * declaring an {@link org.fogofwarlabs.sc4j.engine.animation.AnimationService} interface and registering an implementation in the
 * {@link org.fogofwarlabs.sc4j.engine.animation.AnimationServices} of its animation system. Its instructions look their services up by interface
 * ({@code context.require(TorchEffects.class)}), read and write the animation state only through the context, and keep no state of their own.
 */
package org.fogofwarlabs.sc4j.engine.animation;
