package org.fogofwarlabs.sc4j.engine.animation.effect;

/**
 * Represents one sound a client started for a tick ({@link SoundPlayer#play}): the time it still plays and its stop, by which a rollback that
 * removes the tick takes the sound back. The engine client's {@code PlayingSound}, which its sound channels return for every sound they play,
 * is one. Whoever takes the sound back decides how much of it must be left for a stop ({@link SoundEffectListener}).
 */
public interface SoundPlayback {
    /**
     * @return the time the sound still plays in nanoseconds, {@code 0} once it ended or was stopped
     */
    long getRemainingNanos();


    /**
     * Stops the sound if it still plays; otherwise nothing happens.
     */
    void stop();
}
