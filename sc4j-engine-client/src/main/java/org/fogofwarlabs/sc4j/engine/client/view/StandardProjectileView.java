package org.fogofwarlabs.sc4j.engine.client.view;

import org.fogofwarlabs.sc4j.engine.animation.system.VisualState;
import org.fogofwarlabs.sc4j.engine.content.type.MotionProfile;
import org.fogofwarlabs.sc4j.engine.content.type.VisualType;
import org.fogofwarlabs.sc4j.engine.entity.Projectile;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.movement.Direction;
import org.fogofwarlabs.sc4j.engine.movement.MotionState;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Reads one pool slot of the game's projectile pool as the engine default {@link ProjectileView}. The flight is the slot's pool generation.
 */
final class StandardProjectileView implements ProjectileView {
    private final @NotNull EntityPool<@NotNull Projectile> pool;
    private final @NotNull MotionState motion;
    private final @Nullable VisualState visuals;

    private final @NotNull Projectile projectile;

    /**
     * Creates a {@link StandardProjectileView} instance.
     *
     * @param pool       the game's projectile pool
     * @param motion     the motion state of the projectiles
     * @param visuals    the visual state of the projectiles, or {@code null} if the game does not animate them
     * @param projectile the projectile of one slot of the pool
     */
    StandardProjectileView(@NotNull EntityPool<@NotNull Projectile> pool, @NotNull MotionState motion, @Nullable VisualState visuals,
                           @NotNull Projectile projectile) {
        this.pool    = pool;
        this.motion  = motion;
        this.visuals = visuals;

        this.projectile = projectile;
    }

    /**
     * @return the projectile
     */
    @Override
    public @NotNull Projectile getProjectile() {
        return this.projectile;
    }

    /**
     * @return the flight of the projectile's pool slot, which changes when the slot is reused
     */
    @Override
    public int getFlight() {
        return this.pool.getGeneration(this.projectile.getIndex());
    }

    /**
     * @return the motion profile of the projectile, or {@code null} if it has none
     */
    @Override
    public @Nullable MotionProfile findMotionProfile() {
        return this.motion.findMotionProfile(this.projectile);
    }

    /**
     * @return the visual type the projectile shows, or {@code null} for none
     */
    @Override
    public @Nullable VisualType findVisualType() {
        VisualState attachedVisuals = this.visuals;

        return attachedVisuals != null ? attachedVisuals.findVisualType(this.projectile) : null;
    }

    /**
     * @return the frame the projectile's visual shows; the facing row comes from the heading
     */
    @Override
    public int getVisualFrame() {
        VisualState attachedVisuals = this.visuals;

        return attachedVisuals != null ? attachedVisuals.getFrame(this.projectile) : 0;
    }

    /**
     * @return the world x of the projectile's ground position
     */
    @Override
    public int getX() {
        return this.projectile.getPositionX();
    }

    /**
     * @return the world y of the projectile's ground position
     */
    @Override
    public int getY() {
        return this.projectile.getPositionY();
    }

    /**
     * @return the direction the projectile flies
     */
    @Override
    public @NotNull Direction getHeading() {
        return this.motion.getHeading(this.projectile);
    }
}
