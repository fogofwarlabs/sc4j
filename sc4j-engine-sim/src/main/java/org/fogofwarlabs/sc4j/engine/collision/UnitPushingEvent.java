package org.fogofwarlabs.sc4j.engine.collision;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.event.EventChannel;
import org.fogofwarlabs.sc4j.engine.event.EventType;
import org.fogofwarlabs.sc4j.engine.event.PreEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Asks which of two overlapping units a push moves apart, for each overlapping pair the collision phase separates. The collision system fills the
 * answer of its own rules ({@link PushKind}); a listener changes it ({@link #setPush}), and a later listener may change it again. A pair that does
 * not overlap is not asked, and a unit that cannot be pushed stays where it is whatever the answer.
 * <p>
 * Every caller publishes through {@link #askListeners}; the rules before it and what an answer moves belong to the caller.
 */
public final class UnitPushingEvent extends PreEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<UnitPushingEvent> TYPE = EventType.pre("collision.unit-pushing", UnitPushingEvent.class,
                                                                                  UnitPushingEvent::new);

    /**
     * Asks the listeners of a channel which of two overlapping units a push moves apart; with no enabled listener the event is not filled.
     *
     * @param channel   the channel of {@link #TYPE} of the game
     * @param unit      the unit whose overlaps are resolved
     * @param otherUnit the overlapping unit
     * @param push      which units the push moves without an answer
     * @return which units the push moves
     */
    public static @NotNull PushKind askListeners(@NotNull EventChannel<UnitPushingEvent> channel, @NotNull Unit unit, @NotNull Unit otherUnit,
                                                 @NotNull PushKind push) {
        if (!channel.isListened()) {
            return push;
        }

        UnitPushingEvent event = channel.prepare();

        event.reset(unit, otherUnit, push);
        channel.publish(event);

        return event.getPush();
    }

    private @Nullable Unit unit;
    private @Nullable Unit otherUnit;

    private @NotNull PushKind push;

    /**
     * Creates a {@link UnitPushingEvent} instance that is not filled.
     */
    private UnitPushingEvent() {
        this.unit      = null;
        this.otherUnit = null;

        this.push = PushKind.BOTH;
    }

    /**
     * @return the unit whose overlaps are resolved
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
     * @return the unit that overlaps it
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
     * @return which units the push moves
     */
    public @NotNull PushKind getPush() {
        return this.push;
    }

    /**
     * Sets which units the push moves.
     *
     * @param push which units the push moves
     * @throws IllegalStateException if no dispatch of the event runs
     */
    public void setPush(@NotNull PushKind push) {
        this.checkDispatching();

        this.push = push;
    }


    /**
     * Fills the event.
     *
     * @param unit      the unit whose overlaps are resolved
     * @param otherUnit the overlapping unit
     * @param push      which units the push moves without an answer
     * @throws IllegalStateException if the event is not open for filling
     */
    public void reset(@NotNull Unit unit, @NotNull Unit otherUnit, @NotNull PushKind push) {
        this.checkFilling();

        this.unit      = unit;
        this.otherUnit = otherUnit;

        this.push = push;
    }
}
