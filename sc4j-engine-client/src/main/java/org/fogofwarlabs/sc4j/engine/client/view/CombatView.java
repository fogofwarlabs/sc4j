package org.fogofwarlabs.sc4j.engine.client.view;

import org.jetbrains.annotations.NotNull;

/**
 * Reads the combat state of one unit ({@link UnitFacets#COMBAT}): hit points, damage layers, armour, weapon damage, kills and attacking. Points are
 * whole points; a started point counts as whole. The facet is present for a unit with a type.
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
     * Returns the number of damage layers of the unit, indexed in the chain order of its type
     * ({@link org.fogofwarlabs.sc4j.engine.rules.combat.DamageLayer}).
     *
     * @return the number of damage layers
     */
    int getDamageLayerCount();

    /**
     * Returns the name of a damage layer.
     *
     * @param layer the layer index, from {@code 0} to the layer count exclusive
     * @return the name of the layer
     * @throws IndexOutOfBoundsException if the unit has no such layer
     */
    @NotNull String getDamageLayerName(int layer);

    /**
     * Returns the points a damage layer holds.
     *
     * @param layer the layer index, from {@code 0} to the layer count exclusive
     * @return the points in whole points
     * @throws IndexOutOfBoundsException if the unit has no such layer
     */
    int getDamageLayerPoints(int layer);

    /**
     * Returns the points a damage layer holds when it is full.
     *
     * @param layer the layer index, from {@code 0} to the layer count exclusive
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
