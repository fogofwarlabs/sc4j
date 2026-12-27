package org.fogofwarlabs.sc4j.engine.event;

import org.jetbrains.annotations.NotNull;

/**
 * Listens to the events of one or more types of a game's {@link EventBus}. A class that listens to several types registers a method reference per
 * type.
 * <p>
 * Determinism contract: the listener keeps its state in the state hash and the snapshot, draws random values only from the game's random
 * generator, uses no clock, no floating point and no identity hash order, and does not keep the event after its call. A listener that does
 * nothing leaves the state hash unchanged.
 *
 * @param <E> the event class
 */
@FunctionalInterface
public interface GameEventListener<E extends GameEvent> {
    /**
     * Called when an event of a type the listener is registered for is published.
     *
     * @param event the event, valid only during the call
     */
    void onEvent(@NotNull E event);
}
