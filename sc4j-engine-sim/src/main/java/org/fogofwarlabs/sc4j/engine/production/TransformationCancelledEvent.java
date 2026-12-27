package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.event.EventCopier;
import org.fogofwarlabs.sc4j.engine.event.EventType;
import org.fogofwarlabs.sc4j.engine.event.PostEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * Announces that the transformation of a unit was cancelled, after the refund and after the unit has the type it had before the
 * transformation started.
 */
public final class TransformationCancelledEvent extends PostEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<TransformationCancelledEvent> TYPE = EventType.post("transformation.cancelled",
                                                                                               TransformationCancelledEvent.class,
                                                                                               TransformationCancelledEvent::new,
                                                                                               TransformationCancelledEvent::copy);

    /**
     * Copies the values of a published event into a copy ({@link EventCopier}).
     */
    private static void copy(@NotNull TransformationCancelledEvent source, @NotNull TransformationCancelledEvent target) {
        target.set(source.getUnit(), source.getPreviousType(), source.getTransformation());
    }


    private @Nullable Unit unit;
    private @Nullable UnitType previousType;
    private @Nullable Transformation transformation;

    /**
     * Creates a {@link TransformationCancelledEvent} instance that is not filled.
     */
    private TransformationCancelledEvent() {
        this.unit           = null;
        this.previousType   = null;
        this.transformation = null;
    }

    /**
     * @return the unit
     * @throws IllegalStateException if the event is not filled
     */
    public @NotNull Unit getUnit() {
        Unit filled = this.unit;

        if (filled == null) {
            throw Exceptions.newIllegalStateException("The event {0} is not filled.", TYPE);
        }

        return filled;
    }

    /**
     * @return the type the unit had before the transformation started
     * @throws IllegalStateException if the event is not filled
     */
    public @NotNull UnitType getPreviousType() {
        UnitType filled = this.previousType;

        if (filled == null) {
            throw Exceptions.newIllegalStateException("The event {0} is not filled.", TYPE);
        }

        return filled;
    }

    /**
     * @return the transformation
     * @throws IllegalStateException if the event is not filled
     */
    public @NotNull Transformation getTransformation() {
        Transformation filled = this.transformation;

        if (filled == null) {
            throw Exceptions.newIllegalStateException("The event {0} is not filled.", TYPE);
        }

        return filled;
    }


    /**
     * Fills the event.
     *
     * @param unit           the unit
     * @param previousType   the type the unit had before the transformation started
     * @param transformation the transformation
     * @throws IllegalStateException if the event is not open for filling
     */
    public void set(@NotNull Unit unit, @NotNull UnitType previousType, @NotNull Transformation transformation) {
        this.checkFilling();

        this.unit           = unit;
        this.previousType   = previousType;
        this.transformation = transformation;
    }


    /**
     * @param other the object to compare with
     * @return {@code true} if the other object is an event of the same class with the same values, {@code false} otherwise
     */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof TransformationCancelledEvent event &&
               event.unit == this.unit &&
               event.previousType == this.previousType &&
               event.transformation == this.transformation;
    }

    /**
     * @return the hash of the values
     */
    @Override
    public int hashCode() {
        int hash = Objects.hashCode(this.unit);

        hash = combineHash(hash, this.previousType);
        hash = combineHash(hash, this.transformation);

        return hash;
    }
}
