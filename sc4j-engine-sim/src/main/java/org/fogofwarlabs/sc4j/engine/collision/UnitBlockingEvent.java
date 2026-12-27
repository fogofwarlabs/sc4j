package org.fogofwarlabs.sc4j.engine.collision;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.event.EventChannel;
import org.fogofwarlabs.sc4j.engine.event.EventType;
import org.fogofwarlabs.sc4j.engine.event.PreEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Asks whether one unit blocks the movement of another, for two units that collide. The collision system fills whether the other unit blocks
 * without an answer; a listener changes it ({@link #setBlocking}), and a later listener may change it again.
 * <p>
 * Every caller publishes through {@link #askListeners}; the checks before it and the value without an answer belong to the caller. Searches and
 * previews between ticks publish the event too, so its listeners change no state and draw no random value.
 */
public final class UnitBlockingEvent extends PreEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<UnitBlockingEvent> TYPE = EventType.pre("collision.unit-blocking", UnitBlockingEvent.class,
                                                                                   UnitBlockingEvent::new);

    /**
     * Asks the listeners of a channel whether one unit blocks the movement of another; with no enabled listener the event is not filled.
     *
     * @param channel   the channel of {@link #TYPE} of the game
     * @param unit      the moving unit
     * @param otherUnit the unit in the way
     * @param blocking  whether the other unit blocks without an answer
     * @return {@code true} if the other unit blocks the moving unit, {@code false} otherwise
     */
    public static boolean askListeners(@NotNull EventChannel<UnitBlockingEvent> channel, @NotNull Unit unit, @NotNull Unit otherUnit,
                                       boolean blocking) {
        if (!channel.isListened()) {
            return blocking;
        }

        UnitBlockingEvent event = channel.prepare();

        event.reset(unit, otherUnit, blocking);
        channel.publish(event);

        return event.isBlocking();
    }

    private @Nullable Unit unit;
    private @Nullable Unit otherUnit;

    private boolean blocking;

    /**
     * Creates a {@link UnitBlockingEvent} instance that is not filled.
     */
    private UnitBlockingEvent() {
        this.unit      = null;
        this.otherUnit = null;

        this.blocking = true;
    }

    /**
     * @return the moving unit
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
     * @return the unit in the way
     * @throws IllegalStateException if the event is not filled
     */
    public @NotNull Unit getOtherUnit() {
        Unit filled = this.otherUnit;

        if (filled == null) {
            throw Exceptions.newIllegalStateException("The event {0} is not filled.", TYPE);
        }

        return filled;
    }

    /**
     * @return {@code true} if the other unit blocks the moving unit, {@code false} otherwise
     */
    public boolean isBlocking() {
        return this.blocking;
    }

    /**
     * Sets whether the other unit blocks the moving unit.
     *
     * @param blocking whether the other unit blocks
     * @throws IllegalStateException if no dispatch of the event runs
     */
    public void setBlocking(boolean blocking) {
        this.checkDispatching();

        this.blocking = blocking;
    }


    /**
     * Fills the event.
     *
     * @param unit      the moving unit
     * @param otherUnit the unit in the way
     * @param blocking  whether the other unit blocks without an answer
     * @throws IllegalStateException if the event is not open for filling
     */
    public void reset(@NotNull Unit unit, @NotNull Unit otherUnit, boolean blocking) {
        this.checkFilling();

        this.unit      = unit;
        this.otherUnit = otherUnit;

        this.blocking = blocking;
    }
}
