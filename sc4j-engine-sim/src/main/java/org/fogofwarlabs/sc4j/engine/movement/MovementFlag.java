package org.fogofwarlabs.sc4j.engine.movement;

/**
 * Names one movement flag of a moving object that the {@link MotionModel} reads and writes. A set of flags is a {@link MovementFlags} value.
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
     * The object is braking. The motion model never sets it and clears it on an instant stop ({@link MovementControl#INSTANT_STOP}); the
     * standard movement system clears it on a new destination and a stop, the standard projectile system on a new destination.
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
