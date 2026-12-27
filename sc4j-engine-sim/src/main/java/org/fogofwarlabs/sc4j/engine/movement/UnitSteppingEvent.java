package org.fogofwarlabs.sc4j.engine.movement;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.event.EventType;
import org.fogofwarlabs.sc4j.engine.event.PreEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Asks before a unit takes the motion step of a tick, once the step is calculated and before it is committed. The movement system fills the
 * position the unit would reach; a listener moves that position ({@link #setPosition}) or cancels the step ({@link #setCancelled}), so the unit
 * stays where it is. The speed, the direction and the movement flags of the step stay as calculated. Positions are world units.
 * <p>
 * Every enabled listener is called, also once one cancelled the step; a listener that does not act on a cancelled step checks
 * {@link #isCancelled()} first.
 */
public final class UnitSteppingEvent extends PreEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<UnitSteppingEvent> TYPE = EventType.pre("movement.unit-stepping", UnitSteppingEvent.class,
                                                                                   UnitSteppingEvent::new);

    private @Nullable Unit unit;

    private int positionX;
    private int positionY;

    private boolean cancelled;

    /**
     * Creates a {@link UnitSteppingEvent} instance that is not filled.
     */
    private UnitSteppingEvent() {
        this.unit = null;

        this.positionX = 0;
        this.positionY = 0;

        this.cancelled = false;
    }

    /**
     * @return the stepping unit, at the position it has before the step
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
     * @return the x coordinate the unit reaches with the step
     */
    public int getPositionX() {
        return this.positionX;
    }

    /**
     * @return the y coordinate the unit reaches with the step
     */
    public int getPositionY() {
        return this.positionY;
    }

    /**
     * Sets the position the unit reaches with the step.
     *
     * @param positionX the x coordinate
     * @param positionY the y coordinate
     * @throws IllegalStateException if no dispatch of the event runs
     */
    public void setPosition(int positionX, int positionY) {
        this.checkDispatching();

        this.positionX = positionX;
        this.positionY = positionY;
    }

    /**
     * @return {@code true} if a listener cancelled the step, so the unit stays where it is, {@code false} otherwise
     */
    public boolean isCancelled() {
        return this.cancelled;
    }

    /**
     * Sets whether the step is cancelled; a later listener may set it again.
     *
     * @param cancelled whether the unit stays where it is
     * @throws IllegalStateException if no dispatch of the event runs
     */
    public void setCancelled(boolean cancelled) {
        this.checkDispatching();

        this.cancelled = cancelled;
    }


    /**
     * Fills the event and clears the cancellation.
     *
     * @param unit      the stepping unit
     * @param positionX the x coordinate the step reaches
     * @param positionY the y coordinate the step reaches
     * @throws IllegalStateException if the event is not open for filling
     */
    public void reset(@NotNull Unit unit, int positionX, int positionY) {
        this.checkFilling();

        this.unit = unit;

        this.positionX = positionX;
        this.positionY = positionY;

        this.cancelled = false;
    }
}
