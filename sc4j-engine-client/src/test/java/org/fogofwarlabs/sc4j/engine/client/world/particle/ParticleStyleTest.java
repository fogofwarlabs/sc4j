package org.fogofwarlabs.sc4j.engine.client.world.particle;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Verifies that a particle style builder rejects values out of range.
 */
final class ParticleStyleTest {
    @Test
    void build_should_reject_values_out_of_range() {
        ParticleStyle splash = new ParticleStyle.Builder().build();

        Assertions.assertThrows(IllegalArgumentException.class, () -> new ParticleStyle.Builder().setCapacity(0).build());
        Assertions.assertThrows(IllegalArgumentException.class, () -> new ParticleStyle.Builder().setLife(2, 1).build());
        Assertions.assertThrows(IllegalArgumentException.class, () -> new ParticleStyle.Builder().setCeiling(10, 2).build());
        Assertions.assertThrows(IllegalArgumentException.class, () -> new ParticleStyle.Builder().setDuration(Float.NaN).build());
        Assertions.assertThrows(IllegalArgumentException.class, () -> new ParticleStyle.Builder().addDeathBurst(splash, 0).build());
    }
}
