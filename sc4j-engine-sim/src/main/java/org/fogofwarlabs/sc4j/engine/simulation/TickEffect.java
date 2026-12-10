package org.fogofwarlabs.sc4j.engine.simulation;

/**
 * Represents one effect of a tick that a client shows or plays, such as a sound or a message, kept by a {@link TickEffects} journal.
 * <p>
 * The journal plays an effect at its next play step ({@link TickEffects#play()}), which may come after later ticks. An effect holds the
 * values it shows from the time it is submitted and does not read pooled entities when it plays.
 */
public interface TickEffect {
    /**
     * Plays the effect.
     */
    void play();

    /**
     * Cancels the effect after a rollback removed it from its tick, such as a sound that still plays.
     *
     * @implSpec Does nothing.
     */
    default void cancel() {
    }
}
