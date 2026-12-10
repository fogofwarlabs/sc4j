package org.fogofwarlabs.sc4j.engine.animation.effect;

/**
 * Represents one sound a client started for a tick ({@link SoundPlayer#play}): the time it still plays and its stop.
 */
public interface SoundPlayback {
    /**
     * @return the time the sound still plays in nanoseconds, {@code 0} once it ended or was stopped
     */
    long getRemainingNanos();


    /**
     * Stops the sound if it still plays.
     */
    void stop();
}
