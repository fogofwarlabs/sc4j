package org.fogofwarlabs.sc4j.engine.event;

import org.jetbrains.annotations.NotNull;

/**
 * Presents the post-events of one or more types of the shown game outside the ticks ({@link PresentationEventBus}). It reads the event and the
 * game view and changes no simulation state.
 * <p>
 * A delivered event keeps its values while a rollback can still retract it, and a retraction passes the same object. Once its tick is confirmed
 * and it was delivered, the bus reuses the object for a later event of its type: a listener that keys what it shows by the event object drops
 * that key when the same object is delivered again.
 *
 * @param <E> the event class
 */
public interface PresentationListener<E extends PostEvent> extends GameEventListener<E> {
    /**
     * Called at a play step with an event of a tick that ran.
     *
     * @param event the event
     */
    @Override
    void onEvent(@NotNull E event);

    /**
     * Called when a rollback took back a predicted event the listener received ({@link Delivery#PREDICTED}), or changed it; the changed event
     * comes anew.
     *
     * @param event the event the listener received
     * @implSpec Does nothing.
     */
    default void onRetracted(@NotNull E event) {
    }

    /**
     * Called when the shown course jumped: after a restore to a confirmed tick, after ticks that ran without presentation such as the ticks of a
     * replay seek, and after the bus moved to another simulation. The events of the jump are not delivered; the listener rebuilds what it shows
     * from the game view.
     *
     * @implSpec Does nothing.
     */
    default void onResync() {
    }
}
