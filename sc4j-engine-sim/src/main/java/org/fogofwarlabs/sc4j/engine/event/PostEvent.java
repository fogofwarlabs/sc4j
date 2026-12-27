package org.fogofwarlabs.sc4j.engine.event;

import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * Holds an event that a system publishes after it decided, on every path that makes the change: a command, a trigger, a change method called by a
 * listener and a replacement system. The event is read-only for its listeners: its fill methods fail once it is published
 * ({@link #checkFilling()}).
 * <p>
 * A listener sees the decided state. A change it makes takes effect from the next step of the publishing routine; the publishing system reads no
 * stale local value after the publish. Any other use is the listener's own responsibility; the engine does not guard against it.
 * <p>
 * A post-event that presentation listeners receive ({@link PresentationEventBus}) has a copier
 * ({@link EventType#post(String, Class, java.util.function.Supplier, EventCopier)}) and compares its values by {@link Object#equals} and
 * {@link Object#hashCode}; {@link #combineHash} combines the hash codes of its values.
 * <p>
 * The name of a post-event class ends in the past participle of what happened ({@code UnitRemovedEvent}), the name of its type starts with the
 * publishing system ({@code lifecycle.unit-removed}).
 */
public abstract class PostEvent extends GameEvent {
    /**
     * The odd multiplier of {@link #combineHash}.
     */
    private static final int HASH_MULTIPLIER = 31;

    /**
     * Combines a hash with the hash code of a value, for the {@link Object#hashCode} of an event's values.
     *
     * @param hash  the hash of the values before
     * @param value the value, or {@code null}
     * @return the combined hash
     */
    protected static int combineHash(int hash, @Nullable Object value) {
        return HASH_MULTIPLIER * hash + Objects.hashCode(value);
    }

    /**
     * Combines a hash with an integer value, for the {@link Object#hashCode} of an event's values.
     *
     * @param hash  the hash of the values before
     * @param value the value
     * @return the combined hash
     */
    protected static int combineHash(int hash, int value) {
        return HASH_MULTIPLIER * hash + value;
    }

    /**
     * Combines a hash with a boolean value, for the {@link Object#hashCode} of an event's values.
     *
     * @param hash  the hash of the values before
     * @param value the value
     * @return the combined hash
     */
    protected static int combineHash(int hash, boolean value) {
        return HASH_MULTIPLIER * hash + Boolean.hashCode(value);
    }


    /**
     * Creates a {@link PostEvent} instance that is neither filled nor dispatched.
     */
    protected PostEvent() {
    }
}
