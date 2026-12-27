package org.fogofwarlabs.sc4j.engine.client.world.particle;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Verifies that a point shape starts the particles at the emitter within its arc.
 */
final class PointShapeTest {
    private static final float TOLERANCE = 1.0e-3f;

    @Test
    void point_starts_the_particles_at_the_emitter_within_the_arc() {
        ParticleStyle spray = new ParticleStyle.Builder().setShape(new PointShape(90, 60)).setSpeed(20, 20).build();
        StandardParticleSystem particles = new StandardParticleSystem(32, 5);
        StandardParticleEmitter emitter = particles.createEmitter(spray, 1);
        ParticleBuffer buffer = emitter.getParticles();

        emitter.setPosition(40, 50, 6);
        emitter.emit(12);

        for (int index = 0; index < buffer.getCount(); index++) {
            double direction = Math.toDegrees(Math.atan2(buffer.getVelocityY(index), buffer.getVelocityX(index)));

            Assertions.assertEquals(40, buffer.getX(index), TOLERANCE);
            Assertions.assertEquals(50, buffer.getY(index), TOLERANCE);
            Assertions.assertEquals(6, buffer.getHeight(index), TOLERANCE);
            Assertions.assertTrue(direction >= 60 - TOLERANCE && direction <= 120 + TOLERANCE, "direction " + direction);
        }
    }
}
