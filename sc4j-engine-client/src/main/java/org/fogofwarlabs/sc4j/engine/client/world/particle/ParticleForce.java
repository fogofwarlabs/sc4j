package org.fogofwarlabs.sc4j.engine.client.world.particle;

import org.jetbrains.annotations.NotNull;

/**
 * Changes the velocities of the particles of an emitter over one step, before the emitter moves them: gravity, buoyancy, drag in the wind,
 * or a force of a game's own. The forces of a style ({@link ParticleStyle.Builder#addForce}) run in the order they were added.
 * <p>
 * A force may also change positions or kill particles ({@link ParticleBuffer#kill}). It keeps no state of particles, so that one force serves
 * every emitter of its styles.
 */
@FunctionalInterface
public interface ParticleForce {
    /**
     * Applies the force to the living particles of an emitter over a step.
     *
     * @param system    the system the emitter belongs to, with its wind
     * @param particles the particles of the emitter
     * @param seconds   the length of the step in seconds
     */
    void apply(@NotNull ParticleSystem system, @NotNull ParticleBuffer particles, float seconds);
}
