package org.fogofwarlabs.sc4j.engine.lifecycle;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.event.EventCopier;
import org.fogofwarlabs.sc4j.engine.event.EventType;
import org.fogofwarlabs.sc4j.engine.event.PostEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * Announces a unit that leaves the game ({@link UnitLifecycle#remove}, {@link UnitLifecycle#removeUntilReleased}), before it becomes dying or its
 * slot is freed: it still has its owner, its type and the lifecycle state it had. The event carries why the unit leaves and who is credited with
 * it.
 */
public final class UnitRemovedEvent extends PostEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<UnitRemovedEvent> TYPE = EventType.post("lifecycle.unit-removed", UnitRemovedEvent.class,
                                                                                   UnitRemovedEvent::new, UnitRemovedEvent::copy);

    /**
     * Copies the values of a published event into a copy ({@link EventCopier}).
     */
    private static void copy(@NotNull UnitRemovedEvent source, @NotNull UnitRemovedEvent target) {
        target.set(source.getUnit(), source.getCause(), source.getCredit());
    }


    private @Nullable Unit unit;
    private @Nullable RemovalCause cause;
    private final @NotNull DamageCredit credit;

    /**
     * Creates a {@link UnitRemovedEvent} instance that is not filled.
     */
    private UnitRemovedEvent() {
        this.unit   = null;
        this.cause  = null;
        this.credit = new DamageCredit();
    }

    /**
     * @return the removed unit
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
     * @return who is credited with the removal; a removal without credit credits nobody
     */
    public @NotNull DamageCredit getCredit() {
        return this.credit;
    }


    /**
     * Fills the event.
     *
     * @param unit   the removed unit
     * @param cause  why the unit leaves the game
     * @param credit who is credited with the removal, or {@code null} for nobody
     * @throws IllegalStateException if the event is not open for filling
     */
    public void set(@NotNull Unit unit, @NotNull RemovalCause cause, @Nullable DamageCredit credit) {
        this.checkFilling();

        this.unit  = unit;
        this.cause = cause;

        if (credit != null) {
            this.credit.set(credit);
        } else {
            this.credit.clear();
        }
    }


    /**
     * @param other the object to compare with
     * @return {@code true} if the other object is an event of the same class with the same values, {@code false} otherwise
     */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof UnitRemovedEvent event && event.unit == this.unit && event.cause == this.cause && event.credit.equals(this.credit);
    }

    /**
     * @return the hash of the values
     */
    @Override
    public int hashCode() {
        int hash = Objects.hashCode(this.unit);

        hash = combineHash(hash, this.cause);
        hash = combineHash(hash, this.credit);

        return hash;
    }
}
