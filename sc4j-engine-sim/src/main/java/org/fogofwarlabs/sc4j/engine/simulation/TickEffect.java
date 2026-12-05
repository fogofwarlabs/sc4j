package org.fogofwarlabs.sc4j.engine.simulation;

/**
 * Represents one effect of a tick that a client shows or plays (a sound, a message, a ping, a camera move), as a {@link TickEffects}
 * journal plays it and cancels it when a rollback removes it again.
 * <p>
 * The journal plays an effect at its next play step ({@link TickEffects#play()}), which may come after later ticks. An effect therefore takes
 * the values it shows (a position, an owner) when it is submitted, and does not read the live state of a pooled entity when it plays: by then
 * the entity may be freed and its slot taken by another entity.
 */
public interface TickEffect {
    /**
     * Plays the effect.
     */
    void play();

    /**
     * Cancels the effect after a rollback removed it from its tick, where it can still be taken back (a long sound that still plays).
     *
     * @implSpec Does nothing: an effect that is over cannot be taken back.
     */
    default void cancel() {
    }
}
