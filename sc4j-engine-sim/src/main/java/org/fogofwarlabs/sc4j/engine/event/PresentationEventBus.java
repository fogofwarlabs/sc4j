package org.fogofwarlabs.sc4j.engine.event;

import org.jetbrains.annotations.NotNull;

/**
 * Delivers the post-events of the shown game to presentation listeners outside the ticks, once per event across rollbacks. The client layer
 * owns the bus; it follows the simulation the client shows, and the subscriptions stay when the shown simulation changes. The engine default is
 * {@link StandardPresentationEventBus}.
 * <p>
 * A subscription receives the events of the ticks from its subscription tick on: the frontier of the shown simulation when it subscribes. The
 * same condition holds for a delivery and a retraction, so a listener is never told of the retraction of an event it did not receive. A closed
 * subscription receives nothing more at once. Within a tick, the events come in publish order across types, and the subscribers of one event
 * in subscription order.
 * <p>
 * Only post-event types with a copier ({@link EventType#post(String, Class, java.util.function.Supplier, EventCopier)}) can be presented.
 * <p>
 * One thread owns the bus and the simulation it follows. Subscribe and unsubscribe between ticks.
 */
public interface PresentationEventBus {
    /**
     * Adds a presentation listener of a post-event type.
     *
     * @param <E>      the event class
     * @param type     the post-event type
     * @param listener the listener
     * @param delivery when the listener receives the events
     * @return the subscription, which only closes ({@link Subscription#close()})
     * @throws IllegalArgumentException if the type is a pre-event type or has no copier
     * @throws IllegalStateException    if a thread other than the owner of the bus calls it
     */
    <E extends PostEvent> @NotNull Subscription addListener(@NotNull EventType<E> type, @NotNull PresentationListener<? super E> listener,
                                                            @NotNull Delivery delivery);

    /**
     * Removes every subscription of a listener object to a post-event type, compared by identity, as closing them does.
     *
     * @param <E>      the event class
     * @param type     the post-event type
     * @param listener the listener; a listener that was not added changes nothing
     * @throws IllegalStateException if a thread other than the owner of the bus calls it
     */
    <E extends PostEvent> void removeListener(@NotNull EventType<E> type, @NotNull PresentationListener<? super E> listener);

    /**
     * Sets the ticks within which a predicted event of a type that a rollback took back matches the same event a later tick publishes: the
     * matched event goes on as delivered, neither retracted nor delivered again, as a sound that keeps playing does.
     *
     * @param type  the post-event type
     * @param ticks the ticks after its own within which a later equal event takes a vanished one over, {@code 0} for none, the default
     * @throws IllegalArgumentException if the type is a pre-event type or has no copier, or the ticks are negative
     * @throws IllegalStateException    if a thread other than the owner of the bus calls it
     */
    void setMatchWindow(@NotNull EventType<? extends PostEvent> type, int ticks);
}
