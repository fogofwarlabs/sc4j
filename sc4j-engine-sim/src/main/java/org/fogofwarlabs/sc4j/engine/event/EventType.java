package org.fogofwarlabs.sc4j.engine.event;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.function.Supplier;

/**
 * Identifies one kind of simulation event: its name, its event class and whether it is a pre-event or a post-event. The event class declares its
 * type as a constant {@code TYPE}; a mod declares the types of its own events the same way. Types compare by identity.
 * <p>
 * The interface of the publishing system says which events it publishes, so a replacement system publishes the same ones.
 *
 * @param <E> the event class
 */
public final class EventType<E extends GameEvent> {
    /**
     * Creates an {@link EventType} instance of a pre-event ({@link PreEvent}).
     *
     * @param <E>        the event class
     * @param name       the name, {@code <publishing system>.<what is decided>}, for diagnostics
     * @param eventClass the event class
     * @param factory    creates the reused event objects of a channel
     * @return the created {@link EventType} instance
     */
    public static <E extends PreEvent> @NotNull EventType<E> pre(@NotNull String name, @NotNull Class<E> eventClass,
                                                                 @NotNull Supplier<? extends E> factory) {
        return new EventType<>(name, eventClass, factory, true, null);
    }

    /**
     * Creates an {@link EventType} instance of a post-event ({@link PostEvent}).
     *
     * @param <E>        the event class
     * @param name       the name, {@code <publishing system>.<what happened>}, for diagnostics
     * @param eventClass the event class
     * @param factory    creates the reused event objects of a channel
     * @return the created {@link EventType} instance
     */
    public static <E extends PostEvent> @NotNull EventType<E> post(@NotNull String name, @NotNull Class<E> eventClass,
                                                                   @NotNull Supplier<? extends E> factory) {
        return new EventType<>(name, eventClass, factory, false, null);
    }

    /**
     * Creates an {@link EventType} instance of a post-event ({@link PostEvent}) that presentation listeners can receive
     * ({@link PresentationEventBus}). The event class compares the values the copier copies by {@link Object#equals} and {@link Object#hashCode}:
     * a rollback that publishes an equal event again keeps the delivered one, an event that is not equal is retracted and delivered anew.
     *
     * @param <E>        the event class
     * @param name       the name, {@code <publishing system>.<what happened>}, for diagnostics
     * @param eventClass the event class, which declares {@link Object#equals} and {@link Object#hashCode} over its values
     * @param factory    creates the reused event objects of a channel and the copies of the presentation
     * @param copier     copies the values of a published event into a copy
     * @return the created {@link EventType} instance
     * @throws IllegalArgumentException if the event class does not declare {@link Object#equals} or {@link Object#hashCode}
     */
    public static <E extends PostEvent> @NotNull EventType<E> post(@NotNull String name, @NotNull Class<E> eventClass,
                                                                   @NotNull Supplier<? extends E> factory, @NotNull EventCopier<E> copier) {
        checkValueEquality(name, eventClass);

        return new EventType<>(name, eventClass, factory, false, copier);
    }

    /**
     * Checks that an event class compares its values instead of its identity.
     */
    private static void checkValueEquality(@NotNull String name, @NotNull Class<?> eventClass) {
        try {
            if (eventClass.getMethod("equals", Object.class).getDeclaringClass() == Object.class ||
                eventClass.getMethod("hashCode").getDeclaringClass() == Object.class) {
                throw Exceptions.newIllegalArgumentException("The class {0} of the copied event type {1} does not declare equals and hashCode.",
                                                             eventClass.getName(), name);
            }
        } catch (NoSuchMethodException exception) {
            throw Exceptions.newIllegalStateException(exception, "The class {0} has no equals or hashCode method.", eventClass.getName());
        }
    }

    private final @NotNull String name;
    private final @NotNull Class<E> eventClass;
    private final @NotNull Supplier<? extends E> factory;
    private final boolean pre;
    private final @Nullable EventCopier<?> copier;

    private EventType(@NotNull String name, @NotNull Class<E> eventClass, @NotNull Supplier<? extends E> factory, boolean pre,
                      @Nullable EventCopier<?> copier) {
        this.name       = name;
        this.eventClass = eventClass;
        this.factory    = factory;
        this.pre        = pre;
        this.copier     = copier;
    }

    /**
     * @return the name, for diagnostics
     */
    public @NotNull String getName() {
        return this.name;
    }

    /**
     * @return the event class
     */
    public @NotNull Class<E> getEventClass() {
        return this.eventClass;
    }

    /**
     * @return {@code true} if the events of the type are pre-events, {@code false} if they are post-events
     */
    public boolean isPre() {
        return this.pre;
    }

    /**
     * @return {@code true} if the type copies its events, so presentation listeners can receive them, {@code false} otherwise
     */
    public boolean hasCopier() {
        return this.copier != null;
    }


    /**
     * Creates an event object of the type.
     *
     * @return the created event
     * @throws IllegalStateException if the factory creates an object of another class
     */
    @NotNull E createEvent() {
        E event = this.factory.get();

        if (!this.eventClass.isInstance(event)) {
            throw Exceptions.newIllegalStateException("The factory of the event type {0} created a {1}.", this.name, event.getClass().getName());
        }

        return event;
    }

    /**
     * Copies the values of a published event into a copy that is open for filling.
     *
     * @param source the published event
     * @param target the copy
     * @throws IllegalStateException if the type has no copier
     */
    @SuppressWarnings("unchecked")
    void copy(@NotNull E source, @NotNull E target) {
        EventCopier<?> found = this.copier;

        if (found == null) {
            throw Exceptions.newIllegalStateException("The event type {0} has no copier.", this.name);
        }

        ((EventCopier<PostEvent>) found).copy((PostEvent) source, (PostEvent) target);
    }

    /**
     * @return the name, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        return this.name;
    }
}
