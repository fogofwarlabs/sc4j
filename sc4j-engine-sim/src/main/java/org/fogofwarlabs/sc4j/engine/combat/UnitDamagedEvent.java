package org.fogofwarlabs.sc4j.engine.combat;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.type.DamageKind;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.event.EventCopier;
import org.fogofwarlabs.sc4j.engine.event.EventType;
import org.fogofwarlabs.sc4j.engine.event.PostEvent;
import org.fogofwarlabs.sc4j.engine.lifecycle.DamageCredit;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * Announces damage a unit took, after its hit points changed and before a lethal hit removes it: the damage to the hit points, the damage its
 * damage layers absorbed, its hit points before the damage and who is credited with it. A hit whose damage layers absorbed all of it is announced
 * with no damage to the hit points.
 */
public final class UnitDamagedEvent extends PostEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<UnitDamagedEvent> TYPE = EventType.post("combat.unit-damaged", UnitDamagedEvent.class,
                                                                                   UnitDamagedEvent::new, UnitDamagedEvent::copy);

    /**
     * Copies the values of a published event into a copy ({@link EventCopier}).
     */
    private static void copy(@NotNull UnitDamagedEvent source, @NotNull UnitDamagedEvent target) {
        target.set(source.getTargetUnit(),
                   source.getCredit(),
                   source.findDamageKind(),
                   source.getDamage(),
                   source.getAbsorbedDamage(),
                   source.getPreviousHitPoints(),
                   source.isLethal());
    }


    private @Nullable Unit targetUnit;
    private final @NotNull DamageCredit credit;
    private @Nullable DamageKind damageKind;

    private int damage;
    private int absorbedDamage;
    private int previousHitPoints;
    private boolean lethal;

    /**
     * Creates a {@link UnitDamagedEvent} instance that is not filled.
     */
    private UnitDamagedEvent() {
        this.targetUnit = null;
        this.credit     = new DamageCredit();
        this.damageKind = null;

        this.damage            = 0;
        this.absorbedDamage    = 0;
        this.previousHitPoints = 0;
        this.lethal            = false;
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
     * @return the damage dealt to the hit points, which may exceed them, in the combat system's fixed-point unit
     */
    public int getDamage() {
        return this.damage;
    }

    /**
     * @return the damage the damage layers absorbed, in the combat system's fixed-point unit
     */
    public int getAbsorbedDamage() {
        return this.absorbedDamage;
    }

    /**
     * @return the hit points of the unit before the damage, in the combat system's fixed-point unit
     */
    public int getPreviousHitPoints() {
        return this.previousHitPoints;
    }

    /**
     * @return {@code true} if the damage used up the hit points, so the unit dies, {@code false} otherwise
     */
    public boolean isLethal() {
        return this.lethal;
    }


    /**
     * Fills the event.
     *
     * @param targetUnit        the damaged unit
     * @param credit            who is credited with the damage, or {@code null} for nobody
     * @param damageKind        the damage kind of the weapon, or {@code null} for none
     * @param damage            the damage dealt to the hit points
     * @param absorbedDamage    the damage the damage layers absorbed
     * @param previousHitPoints the hit points before the damage
     * @param lethal            whether the damage used up the hit points
     * @throws IllegalStateException if the event is not open for filling
     */
    public void set(@NotNull Unit targetUnit, @Nullable DamageCredit credit, @Nullable DamageKind damageKind,
                    int damage, int absorbedDamage, int previousHitPoints, boolean lethal) {
        this.checkFilling();

        this.targetUnit = targetUnit;
        this.damageKind = damageKind;

        if (credit != null) {
            this.credit.set(credit);
        } else {
            this.credit.clear();
        }

        this.damage            = damage;
        this.absorbedDamage    = absorbedDamage;
        this.previousHitPoints = previousHitPoints;
        this.lethal            = lethal;
    }


    /**
     * @param other the object to compare with
     * @return {@code true} if the other object is an event of the same class with the same values, {@code false} otherwise
     */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof UnitDamagedEvent event &&
               event.targetUnit == this.targetUnit &&
               event.credit.equals(this.credit) &&
               event.damageKind == this.damageKind &&
               event.damage == this.damage &&
               event.absorbedDamage == this.absorbedDamage &&
               event.previousHitPoints == this.previousHitPoints &&
               event.lethal == this.lethal;
    }

    /**
     * @return the hash of the values
     */
    @Override
    public int hashCode() {
        int hash = Objects.hashCode(this.targetUnit);

        hash = combineHash(hash, this.credit);
        hash = combineHash(hash, this.damageKind);
        hash = combineHash(hash, this.damage);
        hash = combineHash(hash, this.absorbedDamage);
        hash = combineHash(hash, this.previousHitPoints);
        hash = combineHash(hash, this.lethal);

        return hash;
    }
}
