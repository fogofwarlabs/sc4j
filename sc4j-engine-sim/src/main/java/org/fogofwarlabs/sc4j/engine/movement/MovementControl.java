package org.fogofwarlabs.sc4j.engine.movement;

/**
 * Says what controls the speed of a moving object in the motion model ({@link MotionModel#updateSpeed}). A game whose speed follows rules of its
 * own, such as a speed its animations give, keeps them in its own motion algorithm.
 */
public enum MovementControl {
    /**
     * The object accelerates, brakes and turns by its motion profile.
     */
    MOTION_PROFILE,
    /**
     * The object moves by its motion profile but stops at once at its destination.
     */
    INSTANT_STOP
}
