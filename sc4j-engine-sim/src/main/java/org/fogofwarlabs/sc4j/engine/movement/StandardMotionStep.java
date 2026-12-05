package org.fogofwarlabs.sc4j.engine.movement;

import org.fogofwarlabs.sc4j.engine.entity.PositionedEntity;
import org.jetbrains.annotations.NotNull;

/**
 * Holds the prospective values of one motion step of a motion model and commits them: the step of the engine movement and projectile
 * defaults, and of a mod that moves its objects by the plain motion profile rules. One instance is reused for every step.
 * {@snippet :
 * motionModel.update(step, motion, object, properties);
 * step.commit(motion, object);
 * motionModel.updateFacing(motion, object, properties);
 *}
 * <p>
 * The step keeps the prospective position, exact position and movement flags after the step; the distance and the animation requests are not
 * needed by a plain moving object and are dropped.
 */
public final class StandardMotionStep implements MotionStep {
    private int positionX;
    private int positionY;

    private int fixedPositionX;
    private int fixedPositionY;

    private @NotNull MovementFlags postMovementFlags;

    /**
     * Creates a {@link StandardMotionStep} instance with every value {@code 0}.
     */
    public StandardMotionStep() {
        this.positionX = 0;
        this.positionY = 0;

        this.fixedPositionX = 0;
        this.fixedPositionY = 0;

        this.postMovementFlags = MovementFlags.NONE;
    }

    /**
     * @return the prospective horizontal position in world units
     */
    public int getPositionX() {
        return this.positionX;
    }

    /**
     * Sets the prospective horizontal position.
     *
     * @param positionX the position in world units
     */
    @Override
    public void setPositionX(int positionX) {
        this.positionX = positionX;
    }

    /**
     * @return the prospective vertical position in world units
     */
    public int getPositionY() {
        return this.positionY;
    }

    /**
     * Sets the prospective vertical position.
     *
     * @param positionY the position in world units
     */
    @Override
    public void setPositionY(int positionY) {
        this.positionY = positionY;
    }

    /**
     * @return the prospective horizontal exact position, fixed-point
     */
    @Override
    public int getFixedPositionX() {
        return this.fixedPositionX;
    }

    /**
     * Sets the prospective horizontal exact position.
     *
     * @param fixedPositionX the fixed-point position
     */
    @Override
    public void setFixedPositionX(int fixedPositionX) {
        this.fixedPositionX = fixedPositionX;
    }

    /**
     * @return the prospective vertical exact position, fixed-point
     */
    @Override
    public int getFixedPositionY() {
        return this.fixedPositionY;
    }

    /**
     * Sets the prospective vertical exact position.
     *
     * @param fixedPositionY the fixed-point position
     */
    @Override
    public void setFixedPositionY(int fixedPositionY) {
        this.fixedPositionY = fixedPositionY;
    }

    /**
     * Sets the distance the step covers.
     * <p>
     * The standard step commits the position only.
     *
     * @param speed the fixed-point distance
     */
    @Override
    public void setSpeed(int speed) {
    }

    /**
     * Sets whether the step starts the walking animation.
     * <p>
     * The standard step plays no walking animation.
     *
     * @param starting whether the object starts to move
     */
    @Override
    public void setStartingMovement(boolean starting) {
    }

    /**
     * Sets whether the step ends the walking animation.
     * <p>
     * The standard step plays no walking animation.
     *
     * @param stopping whether the object stops moving
     */
    @Override
    public void setStoppingMovement(boolean stopping) {
    }

    /**
     * Sets the movement flags before the step.
     * <p>
     * The standard step commits the flags after the step only.
     *
     * @param movementFlags the flags
     */
    @Override
    public void setPreMovementFlags(@NotNull MovementFlags movementFlags) {
    }

    /**
     * Sets the movement flags after the step, applied when the step is committed.
     *
     * @param movementFlags the flags
     */
    @Override
    public void setPostMovementFlags(@NotNull MovementFlags movementFlags) {
        this.postMovementFlags = movementFlags;
    }

    /**
     * Commits the step calculated for an object ({@link MotionModel#update}): the target heading becomes the movement direction, the
     * movement flags those after the step, the next speed the current speed, the position and the exact position those of the step. The
     * object turns afterwards ({@link MotionModel#updateFacing}).
     *
     * @param motion the motion state of the object
     * @param object the moving object
     */
    public void commit(@NotNull MotionState motion, @NotNull PositionedEntity object) {
        motion.setTargetHeadingStep(object, motion.getMovementDirectionStep(object));
        motion.setMovementFlags(object, this.postMovementFlags);
        motion.setNextSpeed(object, motion.getCurrentSpeed(object));
        object.setPosition(this.positionX, this.positionY);
        motion.setFixedPositionX(object, this.fixedPositionX);
        motion.setFixedPositionY(object, this.fixedPositionY);
    }
}
