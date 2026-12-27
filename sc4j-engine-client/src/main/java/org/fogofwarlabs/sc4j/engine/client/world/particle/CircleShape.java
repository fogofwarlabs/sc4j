package org.fogofwarlabs.sc4j.engine.client.world.particle;

import org.jetbrains.annotations.NotNull;

import java.util.SplittableRandom;

/**
 * Places the particles evenly over a disc around the emitter on the ground, or on its edge only, each starting outward from the middle: a
 * ring that bursts outward, a splash or a cloud of dust. Distances are in world units.
 */
public class CircleShape implements EmitterShape {
    private static final double FULL_TURN = 2 * Math.PI;

    private final float radius;
    private final boolean edge;

    /**
     * Creates a {@link CircleShape} instance.
     *
     * @param radius the radius of the disc
     * @param edge   whether the particles are placed on the edge only
     */
    public CircleShape(float radius, boolean edge) {
        this.radius = radius;
        this.edge   = edge;
    }

    /**
     * @return the radius of the disc in world units
     */
    public float getRadius() {
        return this.radius;
    }

    /**
     * @return {@code true} if the particles are placed on the edge only, {@code false} if over the whole disc
     */
    public boolean isEdge() {
        return this.edge;
    }


    /**
     * Places a particle being born: sets its offset from the emitter as its position ({@link ParticleBuffer#setPosition}, height {@code 0}) and
     * its ground direction as a unit vector in its velocity ({@link ParticleBuffer#setVelocity}, upward {@code 0}). The emitter then moves it
     * to its own position and scales the direction by the particle's speed.
     * <p>
     * Places the particle at a random angle, on the edge or at a distance that spreads the particles evenly over the disc, and directs it away
     * from the middle.
     *
     * @param random    the random values of the emitter
     * @param particles the particles of the emitter
     * @param index     the index of the particle
     */
    @Override
    public void place(@NotNull SplittableRandom random, @NotNull ParticleBuffer particles, int index) {
        double angle = random.nextDouble() * FULL_TURN;
        float distance = this.edge ? this.radius : this.radius * (float) Math.sqrt(random.nextDouble());
        float directionX = (float) Math.cos(angle);
        float directionY = (float) Math.sin(angle);

        particles.setPosition(index, directionX * distance, directionY * distance, 0);
        particles.setVelocity(index, directionX, directionY, 0);
    }
}
