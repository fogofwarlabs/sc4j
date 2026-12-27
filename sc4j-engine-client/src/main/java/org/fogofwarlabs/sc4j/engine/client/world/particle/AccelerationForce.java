package org.fogofwarlabs.sc4j.engine.client.world.particle;

import org.jetbrains.annotations.NotNull;

/**
 * Accelerates every particle evenly: gravity with a negative height acceleration, buoyancy with a positive one, a steady push along the
 * ground with the ground accelerations. Accelerations are in world units per second squared.
 */
public class AccelerationForce implements ParticleForce {
    private final float accelerationX;
    private final float accelerationY;
    private final float accelerationHeight;

    /**
     * Creates an {@link AccelerationForce} instance.
     *
     * @param accelerationX      the world x acceleration
     * @param accelerationY      the world y acceleration
     * @param accelerationHeight the upward acceleration, negative to pull down
     */
    public AccelerationForce(float accelerationX, float accelerationY, float accelerationHeight) {
        this.accelerationX      = accelerationX;
        this.accelerationY      = accelerationY;
        this.accelerationHeight = accelerationHeight;
    }

    /**
     * @return the world x acceleration in world units per second squared
     */
    public float getAccelerationX() {
        return this.accelerationX;
    }

    /**
     * @return the world y acceleration in world units per second squared
     */
    public float getAccelerationY() {
        return this.accelerationY;
    }

    /**
     * @return the upward acceleration in world units per second squared
     */
    public float getAccelerationHeight() {
        return this.accelerationHeight;
    }


    /**
     * Applies the force to the living particles of an emitter over a step.
     * <p>
     * Adds the accelerations times the step to every velocity.
     *
     * @param system    the system the emitter belongs to, with its wind
     * @param particles the particles of the emitter
     * @param seconds   the length of the step in seconds
     */
    @Override
    public void apply(@NotNull ParticleSystem system, @NotNull ParticleBuffer particles, float seconds) {
        float changeX = this.accelerationX * seconds;
        float changeY = this.accelerationY * seconds;
        float changeHeight = this.accelerationHeight * seconds;

        for (int index = 0; index < particles.getCount(); index++) {
            particles.setVelocity(index, particles.getVelocityX(index) + changeX, particles.getVelocityY(index) + changeY,
                                  particles.getVelocityHeight(index) + changeHeight);
        }
    }
}
