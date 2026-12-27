package org.fogofwarlabs.sc4j.engine.client.world.particle;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Verifies that a circle shape places the particles on its edge or inside it, each starting outward.
 */
final class CircleShapeTest {
    private static final float TOLERANCE = 1.0e-3f;

    @Test
    void edge_circle_places_the_particles_on_the_radius_starting_outward() {
        ParticleStyle ring = new ParticleStyle.Builder().setShape(new CircleShape(30, true)).setSpeed(10, 10).build();
        StandardParticleSystem particles = new StandardParticleSystem(32, 3);
        StandardParticleEmitter emitter = particles.createEmitter(ring, 1);
        ParticleBuffer buffer = emitter.getParticles();

        emitter.setPosition(100, 100, 0);
        emitter.emit(8);

        for (int index = 0; index < buffer.getCount(); index++) {
            float offsetX = buffer.getX(index) - 100;
            float offsetY = buffer.getY(index) - 100;

            Assertions.assertEquals(30, Math.hypot(offsetX, offsetY), TOLERANCE);
            Assertions.assertEquals(10, Math.hypot(buffer.getVelocityX(index), buffer.getVelocityY(index)), TOLERANCE);
            Assertions.assertTrue(offsetX * buffer.getVelocityX(index) + offsetY * buffer.getVelocityY(index) > 0);
        }
    }

    @Test
    void disc_places_the_particles_inside_the_radius() {
        ParticleStyle cloud = new ParticleStyle.Builder().setShape(new CircleShape(30, false)).build();
        StandardParticleSystem particles = new StandardParticleSystem(32, 3);
        StandardParticleEmitter emitter = particles.createEmitter(cloud, 1);
        ParticleBuffer buffer = emitter.getParticles();

        emitter.emit(16);

        for (int index = 0; index < buffer.getCount(); index++) {
            Assertions.assertTrue(Math.hypot(buffer.getX(index), buffer.getY(index)) <= 30 + TOLERANCE);
        }
    }
}
