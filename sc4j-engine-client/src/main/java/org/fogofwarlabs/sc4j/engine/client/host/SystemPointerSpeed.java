package org.fogofwarlabs.sc4j.engine.client.host;

/**
 * Reads and sets the speed of the system pointer for the running session; a speed set this way is not saved to the user's settings.
 * {@link org.fogofwarlabs.sc4j.engine.client.platform.PlatformExtras#findPointerSpeed} finds it where the platform supports it.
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
     * The default system pointer speed.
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
