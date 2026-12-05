package org.fogofwarlabs.sc4j.engine.combat;

import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.WeaponProperties;
import org.fogofwarlabs.sc4j.engine.content.table.TypeTable;
import org.fogofwarlabs.sc4j.engine.content.type.*;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.hook.HookList;
import org.fogofwarlabs.sc4j.engine.lifecycle.RemovalCause;
import org.fogofwarlabs.sc4j.engine.math.FixedPointUtils;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.rules.combat.DamageHit;
import org.fogofwarlabs.sc4j.engine.rules.combat.DamageLayer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Keeps the health of the units of the standard combat: hit points and kill counts in the unit columns of the combat system, the damage layers of
 * a new unit, the damage of one hit through damage layers, armor, the damage scale hooks and the minimum damage, and the death of a unit through
 * the unit lifecycle. The rules are those of {@link StandardCombatSystem}.
 */
final class CombatHealth {
    /**
     * The whole in percent.
     */
    static final int PERCENT = 100;

    private final @NotNull Game game;
    private final @NotNull CombatTables tables;
    private final int minimumDamage;

    private final @NotNull IntColumn hitPoints;
    private final @NotNull IntColumn killCounts;

    private final @NotNull IntColumn armors;
    private final @NotNull HookList<DamageScaleHook> damageScaleHooks;

    private final @NotNull DamageHit hit;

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

        this.armors           = tables.getUnitTable().getColumn(UnitProperties.ARMOR);
        this.damageScaleHooks = game.getHooks(StandardCombatSystem.DAMAGE_SCALE);

        this.hit = new DamageHit();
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
        Player owner = unit.getOwner();
        UnitType type = unit.getType();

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
        UnitType type = unit.getType();

        if (unit.getOwner() == null || type == null) {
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
     * Deals damage that armor and damage layers no longer reduce; a unit whose hit points run out dies as a death of the unit lifecycle, and a
     * living attacker counts the kill. A unit without hit points takes none.
     *
     * @param targetUnit   the damaged unit
     * @param amount       the damage in the engine's fixed-point format
     * @param attackerUnit the attacking unit, or {@code null} without attacker
     */
    void dealDamage(@NotNull Unit targetUnit, int amount, @Nullable Unit attackerUnit) {
        int targetHitPoints = this.getHitPoints(targetUnit);

        if (targetHitPoints <= 0) {
            return;
        }

        if (amount < targetHitPoints) {
            this.setHitPoints(targetUnit, targetHitPoints - amount);

            return;
        }

        this.setHitPoints(targetUnit, 0);

        if (attackerUnit != null && attackerUnit != targetUnit && this.getHitPoints(attackerUnit) > 0) {
            this.killCounts.set(attackerUnit.getIndex(), this.killCounts.get(attackerUnit.getIndex()) + 1);
        }

        this.game.getUnitLifecycle().remove(targetUnit, RemovalCause.DEATH);
    }

    /**
     * Deals one hit's share of a weapon's damage to a unit: the weapon damage after the attacker's modifiers times the damage factor and the
     * share, reduced by the unit's damage layers and armor, changed by the damage scale hooks and raised to the minimum damage.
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
        Player attackerOwner = attackerUnit != null ? attackerUnit.getOwner() : null;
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

        if (damageKind != null) {
            for (int index = 0; index < this.damageScaleHooks.size(); index++) {
                damage = this.damageScaleHooks.get(index).scaleDamage(damageKind, targetUnit, damage);
            }
        }

        if (absorbed == 0 && damage < this.minimumDamage) {
            damage = this.minimumDamage;
        }

        this.dealDamage(targetUnit, damage, attackerUnit);
    }

    /**
     * Returns the armor of a unit in whole points: its type's after its owner's {@link Stat#ARMOR} modifiers, {@code 0} without type.
     */
    private int getArmor(@NotNull Unit unit, int typeIndex) {
        Player owner = unit.getOwner();
        UnitType type = unit.getType();
        int baseArmor = typeIndex != TypeRegistry.NO_INDEX ? this.armors.get(typeIndex) : 0;

        return owner != null && type != null ? this.tables.getUnitStat(Stat.ARMOR, owner, type, unit, baseArmor) : baseArmor;
    }
}
