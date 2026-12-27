package org.fogofwarlabs.sc4j.engine.event;

import org.jetbrains.annotations.NotNull;

/**
 * Copies the values of a published post-event into a copy the presentation keeps ({@link EventType#post(String, Class,
 * java.util.function.Supplier, EventCopier)}). The copy is open for filling while the copier runs, so a copier usually passes the source's values
 * to the target's fill method:
 * {@snippet :
 * (source, target) -> target.set(source.getUnit(), source.getCause(), source.getCredit())
 *}
 * The copier copies every value the event's {@link Object#equals} and {@link Object#hashCode} read.
 *
 * @param <E> the event class
 */
@FunctionalInterface
public interface EventCopier<E extends PostEvent> {
    /**
     * Copies the values of a published event into a copy.
     *
     * @param source the published event, valid only during the call
     * @param target the copy, open for filling
     */
    void copy(@NotNull E source, @NotNull E target);
}
