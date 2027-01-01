package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.event.EventCopier;
import org.fogofwarlabs.sc4j.engine.event.EventType;
import org.fogofwarlabs.sc4j.engine.event.PostEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * Announces that the front queue entry of a producer started to wait before it starts, such as for a capacity its owner lacks, once per wait:
 * the entry waits until it starts or leaves the front.
 */
public final class ProductionWaitStartedEvent extends PostEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<ProductionWaitStartedEvent> TYPE = EventType.post("production.wait-started",
                                                                                             ProductionWaitStartedEvent.class,
                                                                                             ProductionWaitStartedEvent::new,
                                                                                             ProductionWaitStartedEvent::copy);

    /**
     * Copies the values of a published event into a copy ({@link EventCopier}).
     */
    private static void copy(@NotNull ProductionWaitStartedEvent source, @NotNull ProductionWaitStartedEvent target) {
        target.set(source.getProducer(), source.getVerdict());
    }


    private @Nullable Unit producer;
    private @Nullable ActionVerdict verdict;

    /**
     * Creates a {@link ProductionWaitStartedEvent} instance that is not filled.
     */
    private ProductionWaitStartedEvent() {
        this.producer = null;
        this.verdict  = null;
    }

    /**
     * @return the producing unit
     * @throws IllegalStateException if the event is not filled
     */
    public @NotNull Unit getProducer() {
        Unit filled = this.producer;

        if (filled == null) {
            throw Exceptions.newIllegalStateException("The event {0} is not filled.", TYPE);
        }

        return filled;
    }

    /**
     * @return the verdict the entry waits on, such as the capacity its owner lacks
     * @throws IllegalStateException if the event is not filled
     */
    public @NotNull ActionVerdict getVerdict() {
        ActionVerdict filled = this.verdict;

        if (filled == null) {
            throw Exceptions.newIllegalStateException("The event {0} is not filled.", TYPE);
        }

        return filled;
    }


    /**
     * Fills the event.
     *
     * @param producer the producing unit
     * @param verdict  the verdict the entry waits on
     * @throws IllegalArgumentException if the verdict allows the entry to start
     * @throws IllegalStateException    if the event is not open for filling
     */
    public void set(@NotNull Unit producer, @NotNull ActionVerdict verdict) {
        this.checkFilling();

        if (verdict.isAllowed()) {
            throw Exceptions.newIllegalArgumentException("The verdict {0} holds nothing back.", verdict);
        }

        this.producer = producer;
        this.verdict  = verdict;
    }


    /**
     * @param other the object to compare with
     * @return {@code true} if the other object is an event of the same class with the same values, {@code false} otherwise
     */
    @Override
    public boolean equals(@Nullable Object other) {
        ActionVerdict filled = this.verdict;

        return other instanceof ProductionWaitStartedEvent event &&
               event.producer == this.producer &&
               (filled != null ? filled.hasSameValues(event.verdict) : event.verdict == null);
    }

    /**
     * @return the hash of the values
     */
    @Override
    public int hashCode() {
        ActionVerdict filled = this.verdict;
        int hash = Objects.hashCode(this.producer);

        hash = combineHash(hash, filled != null ? filled.getReason() : null);
        hash = combineHash(hash, filled != null ? filled.findResourceKind() : null);
        hash = combineHash(hash, filled != null ? filled.findCapacityKind() : null);

        return hash;
    }
}
