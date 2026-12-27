package org.fogofwarlabs.sc4j.engine.client.world.particle;

import org.jetbrains.annotations.NotNull;

import java.util.SplittableRandom;

/**
 * Places the particles an emitter lets out: where around the emitter each is born and in which ground direction it starts, such as a point
 * spraying in all directions, a ring bursting outward or an area of rain. A style has one shape ({@link ParticleStyle.Builder#setShape}).
 */
@FunctionalInterface
public interface EmitterShape {
    /**
     * Places a particle being born: sets its offset from the emitter as its position ({@link ParticleBuffer#setPosition}, height {@code 0}) and
     * its ground direction as a unit vector in its velocity ({@link ParticleBuffer#setVelocity}, upward {@code 0}). The emitter then moves it
     * to its own position and scales the direction by the particle's speed.
     *
     * @param random    the random values of the emitter
     * @param particles the particles of the emitter
     * @param index     the index of the particle
     */
    void place(@NotNull SplittableRandom random, @NotNull ParticleBuffer particles, int index);
}
