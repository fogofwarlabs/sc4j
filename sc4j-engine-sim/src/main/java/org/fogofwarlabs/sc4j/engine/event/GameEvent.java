package org.fogofwarlabs.sc4j.engine.event;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;

/**
 * Holds the values of one simulation event: a {@link PreEvent} before the owning system decides, or a {@link PostEvent} after it decided.
 * <p>
 * A channel reuses one event object per dispatch depth ({@link EventChannel#prepare()}). The publishing system fills the event between
 * {@link EventChannel#prepare()} and {@link EventChannel#publish}; the listeners read it, and set the values of a pre-event, while the dispatch
 * runs. A listener does not keep the event after its call. As the object keeps the values of its last publish, the method that fills an event
 * sets every value, the cancellation and the values listeners set included.
 * <p>
 * An event class is {@code final}, declares its type as a constant {@code TYPE} ({@link EventType#pre}, {@link EventType#post}) and calls
 * {@link #checkFilling()} first in each method that fills it, and {@link #checkDispatching()} first in each method a listener calls to change it.
 */
public abstract class GameEvent {
    private boolean filling;
    private boolean dispatching;

    /**
     * Creates a {@link GameEvent} instance that is neither filled nor dispatched.
     */
    protected GameEvent() {
        this.filling     = false;
        this.dispatching = false;
    }

    /**
     * @return {@code true} if the event is prepared and not yet published, so the publishing system fills it, {@code false} otherwise
     */
    public final boolean isFilling() {
        return this.filling;
    }

    /**
     * @return {@code true} if the dispatch of the event runs, so its listeners are called, {@code false} otherwise
     */
    public final boolean isDispatching() {
        return this.dispatching;
    }


    /**
     * Checks that the event is open for filling; a method that fills the event calls it first.
     *
     * @throws IllegalStateException if the event is not prepared or already published
     */
    protected final void checkFilling() {
        if (!this.filling) {
            throw Exceptions.newIllegalStateException("The event {0} is filled between its prepare and its publish.", this.getClass().getSimpleName());
        }
    }

    /**
     * Checks that the dispatch of the event runs; a method a listener calls to change the event calls it first.
     *
     * @throws IllegalStateException if no dispatch of the event runs
     */
    protected final void checkDispatching() {
        if (!this.dispatching) {
            throw Exceptions.newIllegalStateException("The event {0} is changed only while its dispatch runs.", this.getClass().getSimpleName());
        }
    }

    /**
     * Opens the event for filling.
     */
    final void startFilling() {
        this.filling     = true;
        this.dispatching = false;
    }

    /**
     * Closes the event for filling without a dispatch, such as a copy the presentation keeps.
     */
    final void endFilling() {
        this.filling = false;
    }

    /**
     * Closes the event for filling and starts its dispatch.
     */
    final void startDispatch() {
        this.filling     = false;
        this.dispatching = true;
    }

    /**
     * Ends the dispatch of the event.
     */
    final void endDispatch() {
        this.dispatching = false;
    }
}
