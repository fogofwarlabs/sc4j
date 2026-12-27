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

    /**
     * Called once when the journal no longer holds the effect: at its submit for an effect the journal does not keep (a skipped duplicate, a
     * taken over effect, or one of a tick that is neither kept nor presented), otherwise once its tick is confirmed and it played, was cancelled
     * or was dropped. The journal neither plays nor cancels the effect afterwards, so its owner may reuse it.
     *
     * @implSpec Does nothing.
     */
    default void release() {
    }
}
