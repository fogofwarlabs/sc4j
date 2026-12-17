/**
 * Holds the engine animation instructions:
 * <ul>
 *     <li>program flow: {@link org.fogofwarlabs.sc4j.engine.animation.instruction.Wait},
 *     {@link org.fogofwarlabs.sc4j.engine.animation.instruction.WaitRandom},
 *     {@link org.fogofwarlabs.sc4j.engine.animation.instruction.Jump},
 *     {@link org.fogofwarlabs.sc4j.engine.animation.instruction.RandomJump},
 *     {@link org.fogofwarlabs.sc4j.engine.animation.instruction.Call},
 *     {@link org.fogofwarlabs.sc4j.engine.animation.instruction.Return},
 *     {@link org.fogofwarlabs.sc4j.engine.animation.instruction.End};</li>
 *     <li>the picture: {@link org.fogofwarlabs.sc4j.engine.animation.instruction.ShowFrame};</li>
 *     <li>effect requests through the effect services of the game:
 *     {@link org.fogofwarlabs.sc4j.engine.animation.instruction.PlaySound},
 *     {@link org.fogofwarlabs.sc4j.engine.animation.instruction.FireWeapon},
 *     {@link org.fogofwarlabs.sc4j.engine.animation.instruction.Move}.</li>
 * </ul>
 * Only {@code WaitRandom} and {@code RandomJump} draw random values: exactly one each time they run, from the game's random generator.
 */
package org.fogofwarlabs.sc4j.engine.animation.instruction;
