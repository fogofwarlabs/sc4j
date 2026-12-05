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
 * Reads one projectile slot of an engine game's projectile pool: the engine default {@link ProjectileView}. The flight is the slot's pool
 * generation; the heading is the projectile system's direction.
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
     * @param visuals    the visual state of the projectiles, or {@code null} for a game whose animation system does not animate them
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
     * @return the flight of the projectile's pool slot, which changes when the slot carries a new projectile
     */
    @Override
    public int getFlight() {
        return this.pool.getGeneration(this.projectile.getIndex());
    }

    /**
     * @return the motion profile of the projectile, which names its visual, or {@code null} if it has none
     */
    @Override
    public @Nullable MotionProfile getMotionProfile() {
        return this.motion.getMotionProfile(this.projectile);
    }

    /**
     * @return the visual type the projectile shows, from the visual state of the animation system, or {@code null} for none
     */
    @Override
    public @Nullable VisualType getVisualType() {
        VisualState attachedVisuals = this.visuals;

        return attachedVisuals != null ? attachedVisuals.getVisualType(this.projectile) : null;
    }

    /**
     * @return the frame the projectile's visual shows, from the visual state of the animation system; the facing row comes from the heading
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
     * @return the direction the projectile flies, in the resolution of the projectile system's motion model
     */
    @Override
    public @NotNull Direction getHeading() {
        return this.motion.getHeading(this.projectile);
    }
}
