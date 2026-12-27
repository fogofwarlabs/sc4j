package org.fogofwarlabs.sc4j.engine.client.world.particle;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.SplittableRandom;

/**
 * Verifies that a particle buffer of another emitter adds, keeps and removes particles and runs the engine's shapes and forces.
 */
final class ParticleBufferTest {
    private static final float TOLERANCE = 1.0e-3f;

    @Test
    void add_places_a_cleared_particle_after_the_living_ones_until_the_buffer_is_full() {
        ParticleBuffer buffer = new ParticleBuffer(2);

        buffer.setAngle(buffer.add(), 1);
        buffer.truncate(0);

        int index = buffer.add();

        Assertions.assertEquals(0, index);
        Assertions.assertEquals(0, buffer.getAngle(index));
        Assertions.assertEquals(1, buffer.add());
        Assertions.assertThrows(IllegalStateException.class, buffer::add);
    }

    @Test
    void move_and_truncate_remove_a_particle_in_the_order_of_birth() {
        ParticleBuffer buffer = new ParticleBuffer(3);

        for (int frame = 0; frame < 3; frame++) {
            buffer.setFrame(buffer.add(), frame);
        }

        buffer.move(2, 1);
        buffer.truncate(2);

        Assertions.assertEquals(2, buffer.getCount());
        Assertions.assertEquals(0, buffer.getFrame(0));
        Assertions.assertEquals(2, buffer.getFrame(1));
        Assertions.assertThrows(IllegalArgumentException.class, () -> buffer.truncate(3));
    }

    @Test
    void engine_shapes_and_forces_run_on_a_buffer_of_another_emitter() {
        ParticleBuffer buffer = new ParticleBuffer(1);
        StandardParticleSystem particles = new StandardParticleSystem(1, 1);
        int index = buffer.add();

        new CircleShape(30, true).place(new SplittableRandom(1), buffer, index);
        buffer.setVelocity(index, 0, 0, 0);
        new AccelerationForce(0, 0, -10).apply(particles, buffer, 1);

        Assertions.assertEquals(30, Math.hypot(buffer.getX(index), buffer.getY(index)), TOLERANCE);
        Assertions.assertEquals(-10, buffer.getVelocityHeight(index), TOLERANCE);
    }
}
