package org.fogofwarlabs.sc4j.engine.client.world.particle;

import org.jetbrains.annotations.NotNull;

import java.util.SplittableRandom;

/**
 * Places every particle at the emitter, starting in a random direction within an arc around a direction; the whole turn by default. Angles are
 * in degrees from the world x axis toward the world y axis.
 */
public class PointShape implements EmitterShape {
    private static final float FULL_TURN_DEGREES = 360;
    private static final float HALF = 0.5f;

    /**
     * A point that sprays in all directions.
     */
    public static final @NotNull PointShape ALL_DIRECTIONS = new PointShape(0, FULL_TURN_DEGREES);

    private final float direction;
    private final float arc;

    /**
     * Creates a {@link PointShape} instance.
     *
     * @param direction the direction in the middle of the arc in degrees
     * @param arc       the width of the arc in degrees, {@code 0} for the direction alone and {@code 360} for all directions
     */
    public PointShape(float direction, float arc) {
        this.direction = direction;
        this.arc       = arc;
    }

    /**
     * @return the direction in the middle of the arc in degrees
     */
    public float getDirection() {
        return this.direction;
    }

    /**
     * @return the width of the arc in degrees
     */
    public float getArc() {
        return this.arc;
    }


    /**
     * Places a particle being born: sets its offset from the emitter as its position ({@link ParticleBuffer#setPosition}, height {@code 0}) and
     * its ground direction as a unit vector in its velocity ({@link ParticleBuffer#setVelocity}, upward {@code 0}). The emitter then moves it
     * to its own position and scales the direction by the particle's speed.
     * <p>
     * Leaves the particle at the emitter and turns it a random share of the arc away from its middle.
     *
     * @param random    the random values of the emitter
     * @param particles the particles of the emitter
     * @param index     the index of the particle
     */
    @Override
    public void place(@NotNull SplittableRandom random, @NotNull ParticleBuffer particles, int index) {
        double angle = Math.toRadians(this.direction + this.arc * (random.nextDouble() - HALF));

        particles.setPosition(index, 0, 0, 0);
        particles.setVelocity(index, (float) Math.cos(angle), (float) Math.sin(angle), 0);
    }
}
