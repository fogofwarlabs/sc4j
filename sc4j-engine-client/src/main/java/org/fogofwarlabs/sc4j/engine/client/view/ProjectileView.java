package org.fogofwarlabs.sc4j.engine.client.view;

import org.fogofwarlabs.sc4j.engine.content.type.MotionProfile;
import org.fogofwarlabs.sc4j.engine.content.type.VisualType;
import org.fogofwarlabs.sc4j.engine.entity.Projectile;
import org.fogofwarlabs.sc4j.engine.movement.Direction;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Reads one projectile in flight: the projectile, its flight, motion profile, visual, ground position and heading. A pool slot is reused for later
 * projectiles; the flight tells them apart.
 */
public interface ProjectileView {
    /**
     * @return the projectile
     */
    @NotNull Projectile getProjectile();

    /**
     * @return the flight of the projectile's pool slot, which changes when the slot is reused
     */
    int getFlight();

    /**
     * @return the motion profile of the projectile, or {@code null} if it has none
     */
    @Nullable MotionProfile findMotionProfile();

    /**
     * @return the visual type the projectile shows, or {@code null} for none
     */
    @Nullable VisualType findVisualType();

    /**
     * @return the frame the projectile's visual shows; the facing row comes from the heading
     */
    int getVisualFrame();

    /**
     * @return the world x of the projectile's ground position
     */
    int getX();

    /**
     * @return the world y of the projectile's ground position
     */
    int getY();

    /**
     * @return the direction the projectile flies
     */
    @NotNull Direction getHeading();
}
