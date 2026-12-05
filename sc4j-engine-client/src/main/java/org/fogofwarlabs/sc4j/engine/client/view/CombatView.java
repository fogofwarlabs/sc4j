package org.fogofwarlabs.sc4j.engine.client.view;

import org.jetbrains.annotations.NotNull;

/**
 * Reads the combat state of one unit for the client ({@link UnitFacets#COMBAT}): hit points and damage layers in whole points, a started point
 * counted as whole, armour, weapon damage, kills and whether the unit attacks a target in its range. The facet is present for a unit with a
 * type.
 */
public interface CombatView extends UnitFacet {
    /**
     * @return the hit points in whole points
     */
    int getHitPoints();

    /**
     * @return the hit points at full health in whole points, {@code 0} for a unit without hit points
     */
    int getMaximumHitPoints();

    /**
     * Returns the number of damage layers of the unit, for a bar each: the layers of its type in chain order
     * ({@link org.fogofwarlabs.sc4j.engine.rules.combat.DamageLayer}).
     *
     * @return the number of damage layers
     */
    int getDamageLayerCount();

    /**
     * Returns the name of a damage layer, which its bar shows.
     *
     * @param layer the index of the layer, {@code 0} up to the layer count excluded
     * @return the name of the layer
     * @throws IndexOutOfBoundsException if the unit has no such layer
     */
    @NotNull String getDamageLayerName(int layer);

    /**
     * Returns the points a damage layer holds now.
     *
     * @param layer the index of the layer, {@code 0} up to the layer count excluded
     * @return the points in whole points
     * @throws IndexOutOfBoundsException if the unit has no such layer
     */
    int getDamageLayerPoints(int layer);

    /**
     * Returns the points a damage layer holds when it is full.
     *
     * @param layer the index of the layer, {@code 0} up to the layer count excluded
     * @return the points in whole points, {@code 0} if the unit's type has none of the layer
     * @throws IndexOutOfBoundsException if the unit has no such layer
     */
    int getMaximumDamageLayerPoints(int layer);

    /**
     * @return the armour of the unit
     */
    int getArmor();

    /**
     * @return the damage of one attack of the weapon of the unit's first mount, {@code 0} for a unit without weapon
     */
    int getWeaponDamage();

    /**
     * @return the number of units the unit killed
     */
    int getKillCount();

    /**
     * @return {@code true} if the unit attacks its order's target in its range, {@code false} otherwise
     */
    boolean isAttacking();
}
