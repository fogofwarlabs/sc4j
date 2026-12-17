package org.fogofwarlabs.sc4j.engine.movement;

/**
 * Names what controls the speed of a moving object in the motion model ({@link MotionModel#updateSpeed}).
 */
public enum MovementControl {
    /**
     * The object accelerates, brakes and turns by its motion profile.
     */
    MOTION_PROFILE,
    /**
     * The object accelerates and turns by its motion profile, does not brake for its stopping distance and stops at once at its destination.
     */
    INSTANT_STOP
}
