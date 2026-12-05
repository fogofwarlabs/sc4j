package org.fogofwarlabs.sc4j.engine.movement;

/**
 * Names one movement flag of a moving object that the motion model ({@link MotionModel}) reads and writes; a set of them is a
 * {@link MovementFlags} value.
 */
public enum MovementFlag {
    /**
     * Set with every new destination; cleared once the object faces the direction of its waypoint.
     */
    ORDERED,
    /**
     * The object is away from its destination and accelerating.
     */
    ACCELERATING,
    /**
     * The object is braking, as a game's own motion algorithm marks it. The engine's motion model never sets it: it clears it when it stops an
     * object at once ({@link MovementControl#INSTANT_STOP}); the standard movement system clears it with a new destination and a stop, the
     * standard projectile system with a new destination.
     */
    BRAKING,
    /**
     * The object heads through a waypoint short of its destination without braking.
     */
    MOVING;

    /**
     * @return the bit of the flag in {@link MovementFlags#getBits()}
     */
    public int getMask() {
        return 1 << this.ordinal();
    }
}
