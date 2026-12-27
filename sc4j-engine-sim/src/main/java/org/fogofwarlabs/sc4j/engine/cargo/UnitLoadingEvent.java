package org.fogofwarlabs.sc4j.engine.cargo;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.event.EventChannel;
import org.fogofwarlabs.sc4j.engine.event.EventType;
import org.fogofwarlabs.sc4j.engine.event.PreEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Asks whether a unit that the cargo system's rules let board a container boards it, so a game adds refusals of its own rules
 * ({@link #setRefusal}). The cargo system fills the unit and the container; a later listener may set another refusal or clear it.
 * <p>
 * Every check publishes the event through {@link #askListeners} ({@link CargoSystem#checkLoad}), also a preview between ticks, so its listeners
 * change no state and draw no random value.
 */
public final class UnitLoadingEvent extends PreEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<UnitLoadingEvent> TYPE = EventType.pre("cargo.unit-loading", UnitLoadingEvent.class,
                                                                                  UnitLoadingEvent::new);

    /**
     * Asks the listeners of a channel whether a unit boards a container; with no enabled listener the event is not filled.
     *
     * @param channel   the channel of {@link #TYPE} of the game
     * @param unit      the unit that would board
     * @param container the container
     * @return {@link ActionVerdict#ALLOWED} if no listener refused the load, else the refusal
     */
    public static @NotNull ActionVerdict askListeners(@NotNull EventChannel<UnitLoadingEvent> channel, @NotNull Unit unit, @NotNull Unit container) {
        if (!channel.isListened()) {
            return ActionVerdict.ALLOWED;
        }

        UnitLoadingEvent event = channel.prepare();

        event.reset(unit, container);
        channel.publish(event);

        ActionVerdict refusal = event.findRefusal();

        return refusal != null ? refusal : ActionVerdict.ALLOWED;
    }

    private @Nullable Unit unit;
    private @Nullable Unit container;

    private @Nullable ActionVerdict refusal;

    /**
     * Creates a {@link UnitLoadingEvent} instance that is not filled.
     */
    private UnitLoadingEvent() {
        this.unit      = null;
        this.container = null;

        this.refusal = null;
    }

    /**
     * @return the unit that would board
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
     * @return the container
     * @throws IllegalStateException if the event is not filled
     */
    public @NotNull Unit getContainer() {
        Unit filled = this.container;

        if (filled == null) {
            throw Exceptions.newIllegalStateException("The event {0} is not filled.", TYPE);
        }

        return filled;
    }

    /**
     * @return why the load is refused, or {@code null} if the unit boards
     */
    public @Nullable ActionVerdict findRefusal() {
        return this.refusal;
    }

    /**
     * Sets why the load is refused; a later listener may set it again or clear it.
     *
     * @param refusal why the load is refused, or {@code null} to let the unit board
     * @throws IllegalArgumentException if the verdict allows the load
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
     * @return {@code true} if a listener refused the load, {@code false} otherwise
     */
    public boolean isCancelled() {
        return this.refusal != null;
    }


    /**
     * Fills the event and clears the refusal.
     *
     * @param unit      the unit that would board
     * @param container the container
     * @throws IllegalStateException if the event is not open for filling
     */
    public void reset(@NotNull Unit unit, @NotNull Unit container) {
        this.checkFilling();

        this.unit      = unit;
        this.container = container;

        this.refusal = null;
    }
}
