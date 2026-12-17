/**
 * Defines the animation model. An {@link org.fogofwarlabs.sc4j.engine.animation.AnimationLibrary} holds the
 * {@link org.fogofwarlabs.sc4j.engine.animation.AnimationSet} of each visual type, which maps each
 * {@link org.fogofwarlabs.sc4j.engine.content.type.AnimationKind} to an entry of an {@link org.fogofwarlabs.sc4j.engine.animation.AnimationProgram}.
 * A program is a flat array of {@link org.fogofwarlabs.sc4j.engine.animation.AnimationInstruction} objects with labels resolved to positions.
 * <p>
 * The model is immutable and shared by every game. The running state of an animated entity lives in pool columns of the animation system;
 * an instruction reaches it only through its {@link org.fogofwarlabs.sc4j.engine.animation.AnimationContext}.
 * <p>
 * A game adds instructions by extending {@link org.fogofwarlabs.sc4j.engine.animation.AnimationInstruction} and effects by declaring an
 * {@link org.fogofwarlabs.sc4j.engine.animation.AnimationService} interface and registering an implementation in the
 * {@link org.fogofwarlabs.sc4j.engine.animation.AnimationServices} of its animation system.
 */
package org.fogofwarlabs.sc4j.engine.animation;
