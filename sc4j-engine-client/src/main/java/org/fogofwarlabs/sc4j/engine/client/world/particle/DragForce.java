package org.fogofwarlabs.sc4j.engine.client.world.particle;

import org.jetbrains.annotations.NotNull;

/**
 * Slows every particle against the air, which moves with the wind of its system ({@link ParticleSystem#setWind}): the ground velocity moves
 * toward the wind at the ground rate and the upward velocity toward {@code 0} at the height rate, each the share of the difference lost per
 * second. With an upward {@link AccelerationForce} before it, a fast rise slows to a steady climb.
 */
public class DragForce implements ParticleForce {
    private final float groundRate;
    private final float heightRate;

    /**
     * Creates a {@link DragForce} instance.
     *
     * @param groundRate the share of the difference to the wind the ground velocity loses per second, {@code 0} for none
     * @param heightRate the share of the upward velocity lost per second, {@code 0} for none
     */
    public DragForce(float groundRate, float heightRate) {
        this.groundRate = groundRate;
        this.heightRate = heightRate;
    }

    /**
     * @return the share of the difference to the wind the ground velocity loses per second
     */
    public float getGroundRate() {
        return this.groundRate;
    }

    /**
     * @return the share of the upward velocity lost per second
     */
    public float getHeightRate() {
        return this.heightRate;
    }


    /**
     * Applies the force to the living particles of an emitter over a step.
     * <p>
     * Moves the ground velocities toward the system's wind and the upward velocities toward {@code 0}, by the exponential share of the step.
     *
     * @param system    the system the emitter belongs to, with its wind
     * @param particles the particles of the emitter
     * @param seconds   the length of the step in seconds
     */
    @Override
    public void apply(@NotNull ParticleSystem system, @NotNull ParticleBuffer particles, float seconds) {
        float windX = system.getWindX();
        float windY = system.getWindY();
        float groundShare = (float) Math.exp(-this.groundRate * seconds);
        float heightShare = (float) Math.exp(-this.heightRate * seconds);

        for (int index = 0; index < particles.getCount(); index++) {
            particles.setVelocity(index, windX + (particles.getVelocityX(index) - windX) * groundShare,
                                  windY + (particles.getVelocityY(index) - windY) * groundShare, particles.getVelocityHeight(index) * heightShare);
        }
    }
}
