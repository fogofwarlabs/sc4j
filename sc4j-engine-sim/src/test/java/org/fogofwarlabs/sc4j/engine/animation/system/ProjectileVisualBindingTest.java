package org.fogofwarlabs.sc4j.engine.animation.system;

import org.fogofwarlabs.sc4j.engine.entity.Projectile;
import org.fogofwarlabs.sc4j.engine.projectile.OwnMotionProjectileScenario;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests the projectile visual binding: a projectile of a projectile system that keeps its own motion model shows no visual.
 */
final class ProjectileVisualBindingTest {
    private static final int PROJECTILE_X = 10;
    private static final int PROJECTILE_Y = 20;

    @Test
    void find_visual_type_should_return_null_when_the_projectile_system_gives_no_motion_state() {
        OwnMotionProjectileScenario scenario = new OwnMotionProjectileScenario();
        ProjectileVisualBinding binding = new ProjectileVisualBinding();
        Projectile projectile = scenario.placeProjectile(PROJECTILE_X, PROJECTILE_Y);

        binding.attach(scenario.getGame());

        Assertions.assertNull(binding.findVisualType(projectile));
    }
}
