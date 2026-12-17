package org.fogofwarlabs.sc4j.engine.movement;

import org.fogofwarlabs.sc4j.engine.entity.Entity;
import org.fogofwarlabs.sc4j.engine.math.FixedPointUtils;
import org.jetbrains.annotations.NotNull;

/**
 * Reads the motion profile values of a moving entity for a {@link MotionModel}: top speed, acceleration, stopping distance from top speed
 * and whether the turn rate grows while turning. The engine default is {@link TableMotionProfileSource}.
 * <p>
 * Determinism contract: a read depends on the entity, its motion state and the game content only, changes nothing and allocates nothing.
 */
public interface MotionProfileSource {
    /**
     * @param motion the motion state of the entity
     * @param object the moving entity
     * @return the top speed of the entity's motion profile, fixed-point with {@link FixedPointUtils#FRACTION_BITS} fraction bits
     */
    int getTopSpeed(@NotNull MotionState motion, @NotNull Entity object);

    /**
     * @param motion the motion state of the entity
     * @param object the moving entity
     * @return the acceleration of the entity's motion profile, fixed-point with {@link FixedPointUtils#FRACTION_BITS} fraction bits
     */
    int getAcceleration(@NotNull MotionState motion, @NotNull Entity object);

    /**
     * @param motion the motion state of the entity
     * @param object the moving entity
     * @return the stopping distance from top speed, fixed-point with {@link FixedPointUtils#FRACTION_BITS} fraction bits
     */
    int getStoppingDistance(@NotNull MotionState motion, @NotNull Entity object);

    /**
     * @param motion the motion state of the entity
     * @param object the moving entity
     * @return {@code true} if the turn rate of the entity grows by one each tick it turns, {@code false} otherwise
     */
    boolean isAcceleratingTurn(@NotNull MotionState motion, @NotNull Entity object);
}
