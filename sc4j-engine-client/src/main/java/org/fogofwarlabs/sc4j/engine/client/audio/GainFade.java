package org.fogofwarlabs.sc4j.engine.client.audio;

/**
 * Moves a gain linearly from where it was to a target over a time. The fade starts at the first update after it was made, so its time counts on
 * the clock of the updates.
 */
final class GainFade {
    private static final long NOT_STARTED = Long.MIN_VALUE;

    private final float from;
    private final float target;
    private final long millis;

    private long startMillis;

    /**
     * Creates a {@link GainFade} instance that has not started.
     *
     * @param from   the gain at the start
     * @param target the gain at the end
     * @param millis the time of the fade, above {@code 0}
     */
    GainFade(float from, float target, long millis) {
        this.from   = from;
        this.target = target;
        this.millis = millis;

        this.startMillis = NOT_STARTED;
    }

    /**
     * Returns the gain at a time; the first call starts the fade.
     *
     * @param nowMillis the clock of the updates in milliseconds
     * @return the gain, the target once the fade's time passed
     */
    float update(long nowMillis) {
        if (this.startMillis == NOT_STARTED) {
            this.startMillis = nowMillis;
        }

        long elapsed = nowMillis - this.startMillis;

        if (elapsed >= this.millis) {
            return this.target;
        }

        return this.from + (this.target - this.from) * Math.max(0L, elapsed) / this.millis;
    }

    /**
     * @param nowMillis the clock of the updates in milliseconds
     * @return {@code true} if the fade's time passed at the time, {@code false} otherwise
     */
    boolean isDone(long nowMillis) {
        return this.startMillis != NOT_STARTED && nowMillis - this.startMillis >= this.millis;
    }
}
