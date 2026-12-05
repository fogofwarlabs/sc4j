package org.fogofwarlabs.sc4j.engine.movement;

import org.fogofwarlabs.sc4j.engine.entity.Entity;
import org.fogofwarlabs.sc4j.engine.math.FixedPointUtils;
import org.jetbrains.annotations.NotNull;

/**
 * Reads the motion profile values of a moving object that a motion model ({@link MotionModel}) needs: the type's top speed, acceleration and
 * stopping distance from top speed, and whether its turn rate grows while it turns. The engine default {@link TableMotionProfileSource}
 * reads the motion profile table by the motion profile of the object's motion state; a mod that keeps these values otherwise supplies its own.
 * <p>
 * Determinism contract: a read depends on the object, its motion state and the game content only, changes nothing and allocates nothing.
 */
public interface MotionProfileSource {
    /**
     * @param motion the motion state of the object
     * @param object the moving object
     * @return the top speed of the object's motion profile, fixed-point with {@link FixedPointUtils#FRACTION_BITS} fraction bits
     */
    int getTopSpeed(@NotNull MotionState motion, @NotNull Entity object);

    /**
     * @param motion the motion state of the object
     * @param object the moving object
     * @return the acceleration of the object's motion profile, fixed-point with {@link FixedPointUtils#FRACTION_BITS} fraction bits
     */
    int getAcceleration(@NotNull MotionState motion, @NotNull Entity object);

    /**
     * @param motion the motion state of the object
     * @param object the moving object
     * @return the distance the object's motion profile needs to stop from its top speed, fixed-point with {@link FixedPointUtils#FRACTION_BITS} fraction bits
     */
    int getStoppingDistance(@NotNull MotionState motion, @NotNull Entity object);

    /**
     * @param motion the motion state of the object
     * @param object the moving object
     * @return {@code true} if the turn rate of the object grows by one each tick it turns, {@code false} otherwise
     */
    boolean isAcceleratingTurn(@NotNull MotionState motion, @NotNull Entity object);
}
