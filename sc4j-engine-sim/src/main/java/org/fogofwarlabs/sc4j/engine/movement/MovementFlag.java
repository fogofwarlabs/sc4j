package org.fogofwarlabs.sc4j.engine.movement;

/**
 * Names one movement flag of a moving object that the {@link MotionModel} reads and writes. A set of flags is a {@link MovementFlags} value.
 */
public enum MovementFlag {
    /**
     * Set with every new destination and turn ({@link MovementSystem#turnTo}); cleared once the object faces its desired movement direction.
     */
    ORDERED,
    /**
     * Set while the object is away from its destination; the object moves by its velocity only while the flag is set.
     */
    ACCELERATING,
    /**
     * The object is braking. The motion model never sets it and clears it on an instant stop ({@link MovementControl#INSTANT_STOP});
     * {@link StandardMovementSystem} clears it on a new destination and a stop, the engine default projectile system on a new destination.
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
