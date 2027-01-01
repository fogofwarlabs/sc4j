package org.fogofwarlabs.sc4j.engine.animation.effect;

import org.fogofwarlabs.sc4j.engine.animation.Animated;
import org.fogofwarlabs.sc4j.engine.content.type.VisualType;
import org.fogofwarlabs.sc4j.engine.entity.Entity;
import org.fogofwarlabs.sc4j.engine.entity.Projectile;
import org.fogofwarlabs.sc4j.engine.game.SkirmishScenario;
import org.fogofwarlabs.sc4j.engine.projectile.OwnMotionProjectileScenario;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests the engine default movement effects: a projectile of a projectile system that keeps its own motion model does not move.
 */
final class StandardMovementEffectsTest {
    private static final int PROJECTILE_X = 10;
    private static final int PROJECTILE_Y = 20;
    private static final int DISTANCE = 8;

    /**
     * Shows an entity without visual.
     */
    private static final class ShownEntity implements Animated {
        private final @NotNull Entity entity;

        private ShownEntity(@NotNull Entity entity) {
            this.entity = entity;
        }

        @Override
        public @NotNull Entity getEntity() {
            return this.entity;
        }

        @Override
        public @Nullable VisualType findVisualType() {
            return null;
        }

        @Override
        public int getFrame() {
            return 0;
        }


        @Override
        public void showFrame(int frame) {
        }
    }

    @Test
    void move_should_leave_a_projectile_in_place_when_the_projectile_system_gives_no_motion_state() {
        OwnMotionProjectileScenario scenario = new OwnMotionProjectileScenario();
        StandardMovementEffects effects = new StandardMovementEffects(SkirmishScenario.MOTION_MODEL);
        Projectile projectile = scenario.placeProjectile(PROJECTILE_X, PROJECTILE_Y);

        effects.attach(scenario.getGame());
        effects.move(new ShownEntity(projectile), DISTANCE);

        Assertions.assertEquals(PROJECTILE_X, projectile.getPositionX());
        Assertions.assertEquals(PROJECTILE_Y, projectile.getPositionY());
    }
}
