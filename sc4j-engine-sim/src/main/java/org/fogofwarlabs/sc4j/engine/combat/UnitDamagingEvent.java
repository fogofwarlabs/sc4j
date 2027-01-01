package org.fogofwarlabs.sc4j.engine.combat;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.type.DamageKind;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.event.EventType;
import org.fogofwarlabs.sc4j.engine.event.PreEvent;
import org.fogofwarlabs.sc4j.engine.lifecycle.DamageCredit;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Asks for the damage a unit takes to its hit points, before the combat system deals it: a listener changes the damage ({@link #setDamage}), for
 * example to halve one damage kind against large units, and a later listener may change it again. A weapon hit asks after its damage layers and
 * armor; damage dealt without a weapon ({@link CombatSystem#dealDamage}) asks with its amount. A listener may change its own state and draw random
 * values from the game's random generator.
 */
public final class UnitDamagingEvent extends PreEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<UnitDamagingEvent> TYPE = EventType.pre("combat.unit-damaging", UnitDamagingEvent.class,
                                                                                   UnitDamagingEvent::new);

    private @Nullable Unit targetUnit;
    private final @NotNull DamageCredit credit;
    private @Nullable DamageKind damageKind;

    private int damage;

    /**
     * Creates a {@link UnitDamagingEvent} instance that is not filled.
     */
    private UnitDamagingEvent() {
        this.targetUnit = null;
        this.credit     = new DamageCredit();
        this.damageKind = null;

        this.damage = 0;
    }

    /**
     * @return the damaged unit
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
     * @return who is credited with the damage; damage without credit credits nobody
     */
    public @NotNull DamageCredit getCredit() {
        return this.credit;
    }

    /**
     * @return the damage kind of the weapon, or {@code null} for a weapon without damage kind or damage without weapon
     */
    public @Nullable DamageKind findDamageKind() {
        return this.damageKind;
    }

    /**
     * @return the damage to the hit points, in the combat system's fixed-point unit
     */
    public int getDamage() {
        return this.damage;
    }

    /**
     * Sets the damage to the hit points.
     *
     * @param damage the damage, in the combat system's fixed-point unit
     * @throws IllegalStateException if no dispatch of the event runs
     */
    public void setDamage(int damage) {
        this.checkDispatching();

        this.damage = damage;
    }


    /**
     * Fills the event.
     *
     * @param targetUnit the damaged unit
     * @param credit     who is credited with the damage, or {@code null} for nobody
     * @param damageKind the damage kind of the weapon, or {@code null} for none
     * @param damage     the damage to the hit points before the listeners, in the combat system's fixed-point unit
     * @throws IllegalStateException if the event is not open for filling
     */
    public void reset(@NotNull Unit targetUnit, @Nullable DamageCredit credit, @Nullable DamageKind damageKind, int damage) {
        this.checkFilling();

        this.targetUnit = targetUnit;
        this.damageKind = damageKind;

        if (credit != null) {
            this.credit.set(credit);
        } else {
            this.credit.clear();
        }

        this.damage = damage;
    }
}
