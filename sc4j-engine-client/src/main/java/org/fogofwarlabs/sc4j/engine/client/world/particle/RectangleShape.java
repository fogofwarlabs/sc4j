package org.fogofwarlabs.sc4j.engine.client.world.particle;

import org.jetbrains.annotations.NotNull;

import java.util.SplittableRandom;

/**
 * Places the particles evenly over a rectangle of the ground centred on the emitter, each starting in a random direction: rain or snow over an
 * area, sparks over a building's footprint. Distances are in world units.
 */
public class RectangleShape implements EmitterShape {
    private static final double FULL_TURN = 2 * Math.PI;
    private static final float HALF = 0.5f;

    private final float width;
    private final float height;

    /**
     * Creates a {@link RectangleShape} instance.
     *
     * @param width  the extent along the world x axis
     * @param height the extent along the world y axis
     */
    public RectangleShape(float width, float height) {
        this.width  = width;
        this.height = height;
    }

    /**
     * @return the extent along the world x axis in world units
     */
    public float getWidth() {
        return this.width;
    }

    /**
     * @return the extent along the world y axis in world units
     */
    public float getHeight() {
        return this.height;
    }


    /**
     * Places a particle being born: sets its offset from the emitter as its position ({@link ParticleBuffer#setPosition}, height {@code 0}) and
     * its ground direction as a unit vector in its velocity ({@link ParticleBuffer#setVelocity}, upward {@code 0}). The emitter then moves it
     * to its own position and scales the direction by the particle's speed.
     * <p>
     * Places the particle at a random point of the rectangle with a random direction.
     *
     * @param random    the random values of the emitter
     * @param particles the particles of the emitter
     * @param index     the index of the particle
     */
    @Override
    public void place(@NotNull SplittableRandom random, @NotNull ParticleBuffer particles, int index) {
        float offsetX = this.width * ((float) random.nextDouble() - HALF);
        float offsetY = this.height * ((float) random.nextDouble() - HALF);
        double angle = random.nextDouble() * FULL_TURN;

        particles.setPosition(index, offsetX, offsetY, 0);
        particles.setVelocity(index, (float) Math.cos(angle), (float) Math.sin(angle), 0);
    }
}
