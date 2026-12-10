/**
 * Declares the engine effect services of the animations and their engine defaults:
 * <ul>
 *     <li>{@link org.fogofwarlabs.sc4j.engine.animation.effect.SoundEffects}
 *     ({@link org.fogofwarlabs.sc4j.engine.animation.effect.StandardSoundEffects}), played on the client by a
 *     {@link org.fogofwarlabs.sc4j.engine.animation.effect.SoundEffectListener} through a
 *     {@link org.fogofwarlabs.sc4j.engine.animation.effect.SoundPlayer};</li>
 *     <li>{@link org.fogofwarlabs.sc4j.engine.animation.effect.MovementEffects}
 *     ({@link org.fogofwarlabs.sc4j.engine.animation.effect.StandardMovementEffects});</li>
 *     <li>{@link org.fogofwarlabs.sc4j.engine.animation.effect.WeaponEffects}
 *     ({@link org.fogofwarlabs.sc4j.engine.animation.effect.StandardWeaponEffects}).</li>
 * </ul>
 * A game registers one instance of each service it uses in the {@link org.fogofwarlabs.sc4j.engine.animation.AnimationServices} of its
 * animation system. A game may also register its sound effects as a system
 * ({@link org.fogofwarlabs.sc4j.engine.animation.effect.SoundEffects#KEY}); a game that does both registers the same instance.
 */
package org.fogofwarlabs.sc4j.engine.animation.effect;
