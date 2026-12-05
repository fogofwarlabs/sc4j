package org.fogofwarlabs.sc4j.engine.client.host;

/**
 * Reads and sets the speed of the system pointer for the running session, for a client whose options scale the mouse sensitivity. A speed set
 * this way is not saved to the user's settings; a client gives the original speed back when it loses the focus or ends.
 * <p>
 * An operating system extra of the client platform ({@link org.fogofwarlabs.sc4j.engine.client.platform.PlatformExtras#findPointerSpeed}):
 * not every platform lets a program set the pointer speed.
 */
public interface SystemPointerSpeed {
    /**
     * The slowest pointer speed.
     */
    int MINIMUM_SPEED = 1;
    /**
     * The fastest pointer speed.
     */
    int MAXIMUM_SPEED = 20;
    /**
     * The speed a system starts with, the middle of the range.
     */
    int DEFAULT_SPEED = 10;

    /**
     * Reads the current system pointer speed.
     *
     * @return the speed from {@link #MINIMUM_SPEED} to {@link #MAXIMUM_SPEED}, or {@code -1} if it cannot be read
     * @throws IllegalStateException if the platform call fails
     */
    int readSpeed();

    /**
     * Sets the system pointer speed for the session (not saved).
     *
     * @param speed the speed from {@link #MINIMUM_SPEED} to {@link #MAXIMUM_SPEED}
     * @throws IllegalStateException if the platform refuses the speed or the call fails
     */
    void writeSpeed(int speed);
}
