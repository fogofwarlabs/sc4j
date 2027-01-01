package org.fogofwarlabs.sc4j.engine.lifecycle;

import org.fogofwarlabs.sc4j.engine.content.type.WeaponType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * Holds who is credited with damage or a death: the attacking unit, the attacking player and the weapon, each of which may be missing. A removal
 * with credit ({@link UnitLifecycle#remove(Unit, RemovalCause, DamageCredit)}) passes it to the removal events, which copy its values. A system
 * reuses one instance ({@link #set}). Credits compare by their values.
 */
public final class DamageCredit {
    /**
     * The odd multiplier that combines the hash codes of the values.
     */
    private static final int HASH_MULTIPLIER = 31;

    private @Nullable Unit attackerUnit;
    private @Nullable Player attackerPlayer;
    private @Nullable WeaponType weapon;

    /**
     * Creates a {@link DamageCredit} instance that credits nobody.
     */
    public DamageCredit() {
        this.attackerUnit   = null;
        this.attackerPlayer = null;
        this.weapon         = null;
    }

    /**
     * @return the attacking unit, or {@code null} without one
     */
    public @Nullable Unit findAttackerUnit() {
        return this.attackerUnit;
    }

    /**
     * @return the attacking player, or {@code null} without one
     */
    public @Nullable Player findAttackerPlayer() {
        return this.attackerPlayer;
    }

    /**
     * @return the weapon of the attack, or {@code null} without one
     */
    public @Nullable WeaponType findWeapon() {
        return this.weapon;
    }


    /**
     * Sets the credited attacker.
     *
     * @param attackerUnit   the attacking unit, or {@code null} without one
     * @param attackerPlayer the attacking player, or {@code null} without one
     * @param weapon         the weapon of the attack, or {@code null} without one
     */
    public void set(@Nullable Unit attackerUnit, @Nullable Player attackerPlayer, @Nullable WeaponType weapon) {
        this.attackerUnit   = attackerUnit;
        this.attackerPlayer = attackerPlayer;
        this.weapon         = weapon;
    }

    /**
     * Sets the values of another credit.
     *
     * @param credit the credit to copy
     */
    public void set(@NotNull DamageCredit credit) {
        this.set(credit.attackerUnit, credit.attackerPlayer, credit.weapon);
    }

    /**
     * Sets the credit to nobody.
     */
    public void clear() {
        this.set(null, null, null);
    }


    /**
     * @param other the object to compare with
     * @return {@code true} if the other object is a credit of the same attacking unit, attacking player and weapon, {@code false} otherwise
     */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof DamageCredit credit &&
               credit.attackerUnit == this.attackerUnit &&
               credit.attackerPlayer == this.attackerPlayer &&
               credit.weapon == this.weapon;
    }

    /**
     * @return the hash of the attacking unit, the attacking player and the weapon
     */
    @Override
    public int hashCode() {
        int hash = Objects.hashCode(this.attackerUnit);

        hash = HASH_MULTIPLIER * hash + Objects.hashCode(this.attackerPlayer);
        hash = HASH_MULTIPLIER * hash + Objects.hashCode(this.weapon);

        return hash;
    }
}
