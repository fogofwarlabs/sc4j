package org.fogofwarlabs.sc4j.engine.event;

/**
 * Holds an event that a system publishes before it decides. The publishing system fills the inputs, its listeners read them and change the values
 * the system decides with through getters and setters, and the system reads the values once the dispatch ends.
 * <p>
 * Every enabled listener is called in registration order, also once a listener cancelled the event. A listener that does not act on a cancelled
 * event checks the cancellation first:
 * {@snippet :
 * events.addListener(UnitRemovingEvent.TYPE, event -> {
 *     if (event.isCancelled()) {
 *         return;
 *     }
 *
 *     // ...
 * });
 *}
 * A later listener may change the values and the cancellation an earlier one set. When an earlier listener already changed the game, the order of
 * the registrations decides the outcome.
 * <p>
 * Each pre-event class declares only what it needs. An event that can be cancelled without a reason has {@code setCancelled(boolean)} and
 * {@code isCancelled()}; an event whose cancellation shows the player a reason has {@code setRefusal} with the refusal and {@code isCancelled()}.
 * The setters call {@link #checkDispatching()} first, so a listener cannot change the event after its call. The method that fills the event
 * clears the cancellation and sets the values the listeners change ({@link GameEvent}).
 * <p>
 * A pre-event that a read view also publishes between ticks, such as a preview of the command card or a placement ghost, says so in its
 * Javadoc; its listeners then change no state.
 * <p>
 * The name of a pre-event class ends in the present participle of what is decided ({@code UnitRemovingEvent}), the name of its type starts with
 * the publishing system ({@code lifecycle.unit-removing}).
 */
public abstract class PreEvent extends GameEvent {
    /**
     * Creates a {@link PreEvent} instance that is neither filled nor dispatched.
     */
    protected PreEvent() {
    }
}
