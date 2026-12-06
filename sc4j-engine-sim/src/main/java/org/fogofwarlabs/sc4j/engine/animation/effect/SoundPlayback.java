package org.fogofwarlabs.sc4j.engine.animation.effect;

/**
 * Represents one sound a client started for a tick ({@link SoundPlayer#start}): the time it still plays and its stop, by which a rollback that
 * removes the tick takes the sound back ({@link #cancel}). The engine client's {@code PlayingSound}, which its sound channels return for every
 * sound they play, is one.
 * <p>
 * A cancel stops only a sound with at least {@link #MINIMUM_STOPPED_REMAINDER_NANOS} left: a short sound and the end of a longer one finish.
 */
public interface SoundPlayback {
    /**
     * The least time in nanoseconds a sound must still play for a cancel to stop it: a quarter second.
     */
    long MINIMUM_STOPPED_REMAINDER_NANOS = 250_000_000L;

    /**
     * @return the time the sound still plays in nanoseconds, {@code 0} once it ended or was stopped
     */
    long getRemainingNanos();


    /**
     * Stops the sound if it still plays; otherwise nothing happens.
     */
    void stop();

    /**
     * Takes the sound back after a rollback removed the tick that raised it: stops it if it still plays for at least
     * {@link #MINIMUM_STOPPED_REMAINDER_NANOS}, and otherwise lets it finish.
     */
    default void cancel() {
        if (this.getRemainingNanos() >= MINIMUM_STOPPED_REMAINDER_NANOS) {
            this.stop();
        }
    }
}
