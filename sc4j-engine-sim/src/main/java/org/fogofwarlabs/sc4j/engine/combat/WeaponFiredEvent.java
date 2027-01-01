package org.fogofwarlabs.sc4j.engine.combat;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.entity.Projectile;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.event.EventCopier;
import org.fogofwarlabs.sc4j.engine.event.EventType;
import org.fogofwarlabs.sc4j.engine.event.PostEvent;
import org.fogofwarlabs.sc4j.engine.rules.combat.WeaponMount;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * Announces a weapon mount that fired at a target, after its cooldown started and its projectile was launched, before a weapon without a launched
 * projectile deals its hit. A projectile that cannot move has already hit and ended.
 */
public final class WeaponFiredEvent extends PostEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<WeaponFiredEvent> TYPE = EventType.post("combat.weapon-fired", WeaponFiredEvent.class,
                                                                                   WeaponFiredEvent::new, WeaponFiredEvent::copy);

    /**
     * Copies the values of a published event into a copy ({@link EventCopier}).
     */
    private static void copy(@NotNull WeaponFiredEvent source, @NotNull WeaponFiredEvent target) {
        target.set(source.getAttackerUnit(), source.getMount(), source.getTargetUnit(), source.findProjectile());
    }


    private @Nullable Unit attackerUnit;
    private @Nullable WeaponMount mount;
    private @Nullable Unit targetUnit;
    private @Nullable Projectile projectile;

    /**
     * Creates a {@link WeaponFiredEvent} instance that is not filled.
     */
    private WeaponFiredEvent() {
        this.attackerUnit = null;
        this.mount        = null;
        this.targetUnit   = null;
        this.projectile   = null;
    }

    /**
     * @return the firing unit
     * @throws IllegalStateException if the event is not filled
     */
    public @NotNull Unit getAttackerUnit() {
        Unit filled = this.attackerUnit;

        if (filled == null) {
            throw Exceptions.newIllegalStateException("The event {0} is not filled.", TYPE);
        }

        return filled;
    }

    /**
     * @return the weapon mount that fired
     * @throws IllegalStateException if the event is not filled
     */
    public @NotNull WeaponMount getMount() {
        WeaponMount filled = this.mount;

        if (filled == null) {
            throw Exceptions.newIllegalStateException("The event {0} is not filled.", TYPE);
        }

        return filled;
    }

    /**
     * @return the target unit
     * @throws IllegalStateException if the event is not filled
     */
    public @NotNull Unit getTargetUnit() {
        Unit filled = this.targetUnit;

        if (filled == null) {
            throw Exceptions.newIllegalStateException("The event {0} is not filled.", TYPE);
        }

        return filled;
    }

    /**
     * @return the launched projectile, or {@code null} if the weapon hits at once
     */
    public @Nullable Projectile findProjectile() {
        return this.projectile;
    }


    /**
     * Fills the event.
     *
     * @param attackerUnit the firing unit
     * @param mount        the weapon mount that fired
     * @param targetUnit   the target unit
     * @param projectile   the launched projectile, or {@code null} if the weapon hits at once
     * @throws IllegalStateException if the event is not open for filling
     */
    public void set(@NotNull Unit attackerUnit, @NotNull WeaponMount mount, @NotNull Unit targetUnit, @Nullable Projectile projectile) {
        this.checkFilling();

        this.attackerUnit = attackerUnit;
        this.mount        = mount;
        this.targetUnit   = targetUnit;
        this.projectile   = projectile;
    }


    /**
     * @param other the object to compare with
     * @return {@code true} if the other object is an event of the same class with the same values, {@code false} otherwise
     */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof WeaponFiredEvent event &&
               event.attackerUnit == this.attackerUnit &&
               event.mount == this.mount &&
               event.targetUnit == this.targetUnit &&
               event.projectile == this.projectile;
    }

    /**
     * @return the hash of the values
     */
    @Override
    public int hashCode() {
        int hash = Objects.hashCode(this.attackerUnit);

        hash = combineHash(hash, this.mount);
        hash = combineHash(hash, this.targetUnit);
        hash = combineHash(hash, this.projectile);

        return hash;
    }
}
