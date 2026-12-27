package org.fogofwarlabs.sc4j.engine.lifecycle;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.event.EventType;
import org.fogofwarlabs.sc4j.engine.event.PreEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Asks before a unit leaves the game ({@link UnitLifecycle#remove}, {@link UnitLifecycle#removeUntilReleased}) while it is still in the game. A
 * listener that replaces the removal, for example a death that leaves a changed unit behind, changes the unit and cancels the event; the unit
 * then stays in the game as the listeners left it, and no {@link UnitRemovedEvent} follows. A listener may change the game here; a unit a
 * listener removes itself is not removed a second time.
 * <p>
 * Every enabled listener is called, also once one cancelled the event; a listener that does not act on a cancelled removal checks
 * {@link #isCancelled()} first.
 */
public final class UnitRemovingEvent extends PreEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<UnitRemovingEvent> TYPE = EventType.pre("lifecycle.unit-removing", UnitRemovingEvent.class,
                                                                                   UnitRemovingEvent::new);

    private @Nullable Unit unit;
    private @Nullable RemovalCause cause;
    private final @NotNull DamageCredit credit;

    private boolean cancelled;

    /**
     * Creates a {@link UnitRemovingEvent} instance that is not filled.
     */
    private UnitRemovingEvent() {
        this.unit   = null;
        this.cause  = null;
        this.credit = new DamageCredit();

        this.cancelled = false;
    }

    /**
     * @return the unit about to leave the game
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
     * @return why the unit leaves the game
     * @throws IllegalStateException if the event is not filled
     */
    public @NotNull RemovalCause getCause() {
        RemovalCause filled = this.cause;

        if (filled == null) {
            throw Exceptions.newIllegalStateException("The event {0} is not filled.", TYPE);
        }

        return filled;
    }

    /**
     * Returns who is credited with the removal; a removal without credit credits nobody. Listeners read it only.
     *
     * @return the credit of the removal
     */
    public @NotNull DamageCredit getCredit() {
        return this.credit;
    }

    /**
     * @return {@code true} if a listener cancelled the removal, so the unit stays in the game, {@code false} otherwise
     */
    public boolean isCancelled() {
        return this.cancelled;
    }

    /**
     * Sets whether the removal is cancelled; a later listener may set it again.
     *
     * @param cancelled whether the unit stays in the game
     * @throws IllegalStateException if no dispatch of the event runs
     */
    public void setCancelled(boolean cancelled) {
        this.checkDispatching();

        this.cancelled = cancelled;
    }


    /**
     * Fills the event and clears the cancellation.
     *
     * @param unit   the unit about to leave the game
     * @param cause  why the unit leaves the game
     * @param credit who is credited with the removal, or {@code null} for nobody
     * @throws IllegalStateException if the event is not open for filling
     */
    public void reset(@NotNull Unit unit, @NotNull RemovalCause cause, @Nullable DamageCredit credit) {
        this.checkFilling();

        this.unit  = unit;
        this.cause = cause;

        if (credit != null) {
            this.credit.set(credit);
        } else {
            this.credit.clear();
        }

        this.cancelled = false;
    }
}
