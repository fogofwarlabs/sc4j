package org.fogofwarlabs.sc4j.engine.animation.effect;

import org.fogofwarlabs.sc4j.engine.animation.Animated;
import org.fogofwarlabs.sc4j.engine.entity.Entity;
import org.fogofwarlabs.sc4j.engine.entity.Projectile;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.math.FixedPointUtils;
import org.fogofwarlabs.sc4j.engine.movement.MotionModel;
import org.fogofwarlabs.sc4j.engine.movement.MotionState;
import org.fogofwarlabs.sc4j.engine.movement.MovementSystem;
import org.fogofwarlabs.sc4j.engine.projectile.ProjectileSystem;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Moves animated entities forward, the engine default {@link MovementEffects}: a unit through the movement system ({@link MovementSystem#place}),
 * which keeps its place in the spatial index and its exact position, and a projectile by the motion state of the projectile system. The step is
 * the vector of the entity's heading scaled by the distance ({@link MotionModel#getVectorX}); the entity's position and its exact position move
 * by it, its speed and destination stay. An entity of another kind, a unit of a game without movement system, a unit that is no longer in the
 * game (a dying unit), or a projectile of a projectile system that keeps its own motion model and gives no engine motion state
 * ({@link ProjectileSystem#getMotionState()}) does not move.
 */
public final class StandardMovementEffects implements MovementEffects {
    private final @NotNull MotionModel motionModel;

    private @Nullable MovementSystem movement;
    private @Nullable ProjectileSystem projectiles;

    /**
     * Creates a {@link StandardMovementEffects} instance; it moves nothing until it is attached.
     *
     * @param motionModel the motion model whose direction vectors scale the steps
     */
    public StandardMovementEffects(@NotNull MotionModel motionModel) {
        this.motionModel = motionModel;

        this.movement    = null;
        this.projectiles = null;
    }


    /**
     * Resolves what the service uses from the game. The animation system calls it once, when it is attached.
     * <p>
     * Takes the projectile system and the movement system if the game has one.
     *
     * @param game the game
     */
    @Override
    public void attach(@NotNull Game game) {
        this.movement    = game.findSystem(MovementSystem.KEY);
        this.projectiles = game.getSystem(ProjectileSystem.KEY);
    }

    /**
     * Moves an animated entity forward, in the direction it faces.
     * <p>
     * Moves a unit or a projectile by its heading's vector as the class description says.
     *
     * @param animated the animated entity
     * @param distance the distance in world units
     */
    @Override
    public void move(@NotNull Animated animated, int distance) {
        Entity entity = animated.getEntity();
        MovementSystem attachedMovement = this.movement;
        ProjectileSystem attachedProjectiles = this.projectiles;

        if (entity instanceof Unit unit && unit.isInGame() && attachedMovement != null) {
            MotionState motion = attachedMovement.requireMotionState();
            int direction = this.findDirection(motion, unit);

            attachedMovement.place(unit, unit.getPositionX() + this.motionModel.getVectorX(direction, distance),
                                   unit.getPositionY() + this.motionModel.getVectorY(direction, distance));
        } else if (entity instanceof Projectile projectile && attachedProjectiles != null) {
            MotionState motion = attachedProjectiles.getMotionState();

            if (motion == null) {
                return;
            }

            int direction = this.findDirection(motion, projectile);
            int positionX = projectile.getPositionX() + this.motionModel.getVectorX(direction, distance);
            int positionY = projectile.getPositionY() + this.motionModel.getVectorY(direction, distance);

            projectile.setPosition(positionX, positionY);
            motion.setFixedPositionX(projectile, positionX << FixedPointUtils.FRACTION_BITS);
            motion.setFixedPositionY(projectile, positionY << FixedPointUtils.FRACTION_BITS);
        }
    }

    private int findDirection(@NotNull MotionState motion, @NotNull Entity entity) {
        return motion.getHeading(entity).toResolution(this.motionModel.getDirectionResolution()).getStep();
    }
}
