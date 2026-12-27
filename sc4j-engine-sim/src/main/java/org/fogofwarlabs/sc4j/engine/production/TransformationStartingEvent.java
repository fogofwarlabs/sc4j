package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.event.EventChannel;
import org.fogofwarlabs.sc4j.engine.event.EventType;
import org.fogofwarlabs.sc4j.engine.event.PreEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Asks whether a unit may start a transformation that the transformation system's own rules allow, so a game adds refusals of its own rules
 * ({@link #setRefusal}). The transformation system fills the unit, the type it has before the transformation and the transformation; a later
 * listener may set another refusal or clear it.
 * <p>
 * Every caller publishes through {@link #askListeners}; the checks before it belong to the caller. Previews between ticks publish the event too,
 * so its listeners change no state and draw no random value.
 */
public final class TransformationStartingEvent extends PreEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<TransformationStartingEvent> TYPE = EventType.pre("transformation.starting",
                                                                                             TransformationStartingEvent.class,
                                                                                             TransformationStartingEvent::new);

    /**
     * Asks the listeners of a channel whether a unit may start a transformation; with no enabled listener the event is not filled.
     *
     * @param channel        the channel of {@link #TYPE} of the game
     * @param unit           the unit
     * @param previousType   the type the unit has before the transformation
     * @param transformation the transformation
     * @return {@link ActionVerdict#ALLOWED} if no listener refused the transformation, else the refusal
     */
    public static @NotNull ActionVerdict askListeners(@NotNull EventChannel<TransformationStartingEvent> channel, @NotNull Unit unit,
                                                      @NotNull UnitType previousType, @NotNull Transformation transformation) {
        if (!channel.isListened()) {
            return ActionVerdict.ALLOWED;
        }

        TransformationStartingEvent event = channel.prepare();

        event.reset(unit, previousType, transformation);
        channel.publish(event);

        ActionVerdict refusal = event.findRefusal();

        return refusal != null ? refusal : ActionVerdict.ALLOWED;
    }

    private @Nullable Unit unit;
    private @Nullable UnitType previousType;
    private @Nullable Transformation transformation;

    private @Nullable ActionVerdict refusal;

    /**
     * Creates a {@link TransformationStartingEvent} instance that is not filled.
     */
    private TransformationStartingEvent() {
        this.unit           = null;
        this.previousType   = null;
        this.transformation = null;

        this.refusal = null;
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
     * @return the type the unit has before the transformation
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
     * @return {@code true} if a listener refused the transformation, {@code false} otherwise
     */
    public boolean isCancelled() {
        return this.refusal != null;
    }

    /**
     * @return why the transformation is refused, or {@code null} if it starts
     */
    public @Nullable ActionVerdict findRefusal() {
        return this.refusal;
    }

    /**
     * Sets why the transformation is refused; a later listener may set it again or clear it.
     *
     * @param refusal why the transformation is refused, or {@code null} to let it start
     * @throws IllegalArgumentException if the verdict allows the transformation
     * @throws IllegalStateException    if no dispatch of the event runs
     */
    public void setRefusal(@Nullable ActionVerdict refusal) {
        this.checkDispatching();

        if (refusal != null && refusal.isAllowed()) {
            throw Exceptions.newIllegalArgumentException("The verdict {0} refuses nothing.", refusal);
        }

        this.refusal = refusal;
    }


    /**
     * Fills the event and clears the refusal.
     *
     * @param unit           the unit
     * @param previousType   the type the unit has before the transformation
     * @param transformation the transformation
     * @throws IllegalStateException if the event is not open for filling
     */
    public void reset(@NotNull Unit unit, @NotNull UnitType previousType, @NotNull Transformation transformation) {
        this.checkFilling();

        this.unit           = unit;
        this.previousType   = previousType;
        this.transformation = transformation;

        this.refusal = null;
    }
}
