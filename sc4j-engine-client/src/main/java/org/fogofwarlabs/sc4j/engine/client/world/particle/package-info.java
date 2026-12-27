/**
 * Particles of the client's world view, outside the game's state: the {@link org.fogofwarlabs.sc4j.engine.client.world.particle.ParticleSystem}
 * with its emitters ({@link org.fogofwarlabs.sc4j.engine.client.world.particle.ParticleEmitter}), the engine default
 * {@link org.fogofwarlabs.sc4j.engine.client.world.particle.StandardParticleSystem}, the
 * {@link org.fogofwarlabs.sc4j.engine.client.world.particle.ParticleStyle} that says how particles are let out, born, move and look, its open
 * parts ({@link org.fogofwarlabs.sc4j.engine.client.world.particle.EmitterShape},
 * {@link org.fogofwarlabs.sc4j.engine.client.world.particle.ParticleForce}) with the engine shapes and forces, the values over the life
 * ({@link org.fogofwarlabs.sc4j.engine.client.world.particle.ColorRamp}, {@link org.fogofwarlabs.sc4j.engine.client.world.particle.LifeCurve}),
 * the pictures ({@link org.fogofwarlabs.sc4j.engine.client.world.particle.ParticleSheet}) and the world layer
 * ({@link org.fogofwarlabs.sc4j.engine.client.world.particle.ParticleLayer}).
 * {@link org.fogofwarlabs.sc4j.engine.client.world.particle.ParticleStyleLoader} reads the styles of a pack and
 * {@link org.fogofwarlabs.sc4j.engine.client.world.particle.ImpactParticles} plays styles where projectiles end.
 */
package org.fogofwarlabs.sc4j.engine.client.world.particle;
