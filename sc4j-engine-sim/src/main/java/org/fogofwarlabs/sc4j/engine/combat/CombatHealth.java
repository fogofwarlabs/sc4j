package org.fogofwarlabs.sc4j.engine.combat;

import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.WeaponProperties;
import org.fogofwarlabs.sc4j.engine.content.table.TypeTable;
import org.fogofwarlabs.sc4j.engine.content.type.*;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.event.EventChannel;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.lifecycle.DamageCredit;
import org.fogofwarlabs.sc4j.engine.lifecycle.RemovalCause;
import org.fogofwarlabs.sc4j.engine.math.FixedPointUtils;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.rules.combat.DamageHit;
import org.fogofwarlabs.sc4j.engine.rules.combat.DamageLayer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Keeps the health of the units of the {@link StandardCombatSystem}: hit points and kill counts in unit columns, the damage layers of a spawned
 * unit, the damage of one hit through damage layers, armor, the listeners of {@link UnitDamagingEvent} and the minimum damage, the announcement
 * of the damage ({@link UnitDamagedEvent}) and the death of a unit through the unit lifecycle with the credit of the attacker.
 */
final class CombatHealth {
    /**
     * The full share, in percent.
     */
    static final int PERCENT = 100;

    private final @NotNull Game game;
    private final @NotNull CombatTables tables;
    private final int minimumDamage;

    private final @NotNull IntColumn hitPoints;
    private final @NotNull IntColumn killCounts;

    private final @NotNull IntColumn armors;
    private final @NotNull EventChannel<UnitDamagingEvent> damaging;
    private final @NotNull EventChannel<UnitDamagedEvent> damaged;

    private final @NotNull DamageHit hit;
    private final @NotNull DamageCredit credit;

    /**
     * Creates a {@link CombatHealth} instance over the unit columns of a game.
     *
     * @param game          the game
     * @param tables        the content of the combat
     * @param minimumDamage the smallest damage of a hit no damage layer absorbed any of
     * @param hitPoints     the unit column of the hit points
     * @param killCounts    the unit column of the kill counts
     */
    CombatHealth(@NotNull Game game, @NotNull CombatTables tables, int minimumDamage, @NotNull IntColumn hitPoints, @NotNull IntColumn killCounts) {
        this.game          = game;
        this.tables        = tables;
        this.minimumDamage = minimumDamage;

        this.hitPoints  = hitPoints;
        this.killCounts = killCounts;

        this.armors   = tables.getUnitTable().getColumn(UnitProperties.ARMOR);
        this.damaging = game.getEvents().getChannel(UnitDamagingEvent.TYPE);
        this.damaged  = game.getEvents().getChannel(UnitDamagedEvent.TYPE);

        this.hit    = new DamageHit();
        this.credit = new DamageCredit();
    }

    /**
     * @param unit the unit
     * @return the hit points in the engine's fixed-point format
     */
    int getHitPoints(@NotNull Unit unit) {
        return this.hitPoints.get(unit.getIndex());
    }

    /**
     * @param unit the unit
     * @return the full hit points: the type's after the owner's modifiers, {@code 0} for a unit without type or owner
     */
    int getMaximumHitPoints(@NotNull Unit unit) {
        Player owner = unit.findOwner();
        UnitType type = unit.findType();

        if (owner == null || type == null) {
            return 0;
        }

        int typeHitPoints = this.tables.getUnitTable().get(UnitProperties.HIT_POINTS, type);

        return this.tables.getUnitStat(Stat.HIT_POINTS, owner, type, unit, typeHitPoints) << FixedPointUtils.FRACTION_BITS;
    }

    /**
     * @param unit      the unit
     * @param hitPoints the hit points in the engine's fixed-point format
     */
    void setHitPoints(@NotNull Unit unit, int hitPoints) {
        this.hitPoints.set(unit.getIndex(), hitPoints);
    }

    /**
     * @param unit the unit
     * @return the number of units the unit killed
     */
    int getKillCount(@NotNull Unit unit) {
        return this.killCounts.get(unit.getIndex());
    }


    /**
     * Gives a spawned unit the full hit points of its type and fills every damage layer of its type.
     *
     * @param unit the spawned unit
     */
    void fill(@NotNull Unit unit) {
        UnitType type = unit.findType();

        if (unit.findOwner() == null || type == null) {
            return;
        }

        List<DamageLayer> damageLayers = this.tables.getRules().getDamageLayers(type);

        this.setHitPoints(unit, this.getMaximumHitPoints(unit));

        for (int index = 0; index < damageLayers.size(); index++) {
            DamageLayer layer = damageLayers.get(index);

            layer.setPoints(this.game, unit, layer.getMaximumPoints(this.game, unit));
        }
    }

    /**
     * Deals damage, ignoring armor and damage layers: the listeners of {@link UnitDamagingEvent} change it, then {@link #applyDamage} deals it. A
     * unit without hit points takes none.
     *
     * @param targetUnit the damaged unit
     * @param amount     the damage in the engine's fixed-point format
     * @param credit     who is credited with the damage, or {@code null} for nobody
     */
    void dealDamage(@NotNull Unit targetUnit, int amount, @Nullable DamageCredit credit) {
        if (this.getHitPoints(targetUnit) <= 0) {
            return;
        }

        Unit attackerUnit = credit != null ? credit.findAttackerUnit() : null;
        Player attackerPlayer = credit != null ? credit.findAttackerPlayer() : null;
        WeaponType weapon = credit != null ? credit.findWeapon() : null;
        int damage = this.askDamage(targetUnit, attackerUnit, attackerPlayer, weapon, null, amount);

        this.applyDamage(targetUnit, attackerUnit, attackerPlayer, weapon, null, damage, 0);
    }

    /**
     * Deals one hit's share of a weapon's damage to a unit: the weapon damage after the attacker's modifiers times the damage factor and the
     * share, reduced by the unit's damage layers and armor, changed by the listeners of {@link UnitDamagingEvent} and raised to the minimum damage.
     *
     * @param weapon       the weapon
     * @param attackerUnit the attacking unit, or {@code null} if it no longer lives
     * @param targetUnit   the hit unit
     * @param share        the share of the damage in percent
     */
    void dealHit(@NotNull WeaponType weapon, @Nullable Unit attackerUnit, @NotNull Unit targetUnit, int share) {
        if (this.getHitPoints(targetUnit) <= 0) {
            return;
        }

        TypeTable<WeaponType> weaponTable = this.tables.getWeaponTable();
        Player attackerOwner = attackerUnit != null ? attackerUnit.findOwner() : null;
        int targetTypeIndex = this.tables.getTypeIndex(targetUnit);
        int damage = weaponTable.get(WeaponProperties.DAMAGE, weapon);

        if (attackerUnit != null && attackerOwner != null) {
            damage = this.tables.getWeaponStat(Stat.WEAPON_DAMAGE, attackerOwner, weapon, attackerUnit, damage);
        }

        damage = (damage * weaponTable.get(WeaponProperties.DAMAGE_FACTOR, weapon) << FixedPointUtils.FRACTION_BITS) * share / PERCENT;

        DamageKind damageKind = weaponTable.get(WeaponProperties.DAMAGE_KIND, weapon);
        int absorbed = 0;

        if (targetTypeIndex != TypeRegistry.NO_INDEX) {
            List<DamageLayer> layersOfType = this.tables.getRules().getDamageLayers(targetTypeIndex);

            this.hit.set(targetUnit, attackerUnit, damageKind, damage);

            for (int index = 0; index < layersOfType.size(); index++) {
                DamageLayer layer = layersOfType.get(index);
                int layerDamage = layer.absorbDamage(this.game, this.hit);

                layer.setPoints(this.game, targetUnit, layer.getPoints(this.game, targetUnit) - layerDamage);
                absorbed += layerDamage;
            }

            damage = this.hit.getDamage();
        }

        int armor = this.getArmor(targetUnit, targetTypeIndex) << FixedPointUtils.FRACTION_BITS;

        damage = damage > armor ? damage - armor : 0;
        damage = this.askDamage(targetUnit, attackerUnit, attackerOwner, weapon, damageKind, damage);

        if (absorbed == 0 && damage < this.minimumDamage) {
            damage = this.minimumDamage;
        }

        this.applyDamage(targetUnit, attackerUnit, attackerOwner, weapon, damageKind, damage, absorbed);
    }

    /**
     * Asks the listeners of {@link UnitDamagingEvent} for the damage to the hit points of a unit.
     */
    private int askDamage(@NotNull Unit targetUnit, @Nullable Unit attackerUnit, @Nullable Player attackerPlayer, @Nullable WeaponType weapon,
                          @Nullable DamageKind damageKind, int damage) {
        EventChannel<UnitDamagingEvent> channel = this.damaging;

        if (!channel.isListened()) {
            return damage;
        }

        UnitDamagingEvent event = channel.prepare();

        this.credit.set(attackerUnit, attackerPlayer, weapon);
        event.reset(targetUnit, this.credit, damageKind, damage);
        channel.publish(event);

        return event.getDamage();
    }

    /**
     * Takes damage off the hit points of a unit and announces it ({@link UnitDamagedEvent}). A unit whose hit points run out is then removed with
     * {@link RemovalCause#DEATH} and the credit of the attacking unit, its owner and the weapon, unless a listener already removed it, and a living
     * attacker counts the kill.
     */
    private void applyDamage(@NotNull Unit targetUnit, @Nullable Unit attackerUnit, @Nullable Player attackerPlayer, @Nullable WeaponType weapon,
                             @Nullable DamageKind damageKind, int damage, int absorbed) {
        int targetHitPoints = this.getHitPoints(targetUnit);
        boolean lethal = damage >= targetHitPoints;

        this.setHitPoints(targetUnit, lethal ? 0 : targetHitPoints - damage);

        if (lethal && attackerUnit != null && attackerUnit != targetUnit && this.getHitPoints(attackerUnit) > 0) {
            this.killCounts.set(attackerUnit.getIndex(), this.killCounts.get(attackerUnit.getIndex()) + 1);
        }

        EventChannel<UnitDamagedEvent> channel = this.damaged;

        if (channel.isListened()) {
            UnitDamagedEvent event = channel.prepare();

            this.credit.set(attackerUnit, attackerPlayer, weapon);
            event.set(targetUnit, this.credit, damageKind, damage, absorbed, targetHitPoints, lethal);
            channel.publish(event);
        }

        if (lethal && targetUnit.isInGame()) {
            this.credit.set(attackerUnit, attackerPlayer, weapon);
            this.game.getUnitLifecycle().remove(targetUnit, RemovalCause.DEATH, this.credit);
        }
    }

    /**
     * Returns the armor of a unit in whole points: its type's after its owner's {@link Stat#ARMOR} modifiers, {@code 0} without type.
     */
    private int getArmor(@NotNull Unit unit, int typeIndex) {
        Player owner = unit.findOwner();
        UnitType type = unit.findType();
        int baseArmor = typeIndex != TypeRegistry.NO_INDEX ? this.armors.get(typeIndex) : 0;

        return owner != null && type != null ? this.tables.getUnitStat(Stat.ARMOR, owner, type, unit, baseArmor) : baseArmor;
    }
}
