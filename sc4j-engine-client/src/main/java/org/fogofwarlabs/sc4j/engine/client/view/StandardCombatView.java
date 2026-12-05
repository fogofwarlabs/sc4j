package org.fogofwarlabs.sc4j.engine.client.view;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.combat.CombatSystem;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.WeaponProperties;
import org.fogofwarlabs.sc4j.engine.content.table.TypeTable;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.content.type.WeaponType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.math.FixedPointUtils;
import org.fogofwarlabs.sc4j.engine.order.OrderSystem;
import org.fogofwarlabs.sc4j.engine.rules.combat.DamageLayer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Reads the combat state of one engine unit through the game's {@link CombatSystem}: the engine default {@link CombatView}. Hit points come from
 * the combat system in its fixed-point unit, the damage layers from the game content's rules, the armour from the unit type table, the weapon
 * damage from the weapon of the first mount the combat system gives; the unit attacks while its order's target unit is one it can attack in range.
 */
final class StandardCombatView implements CombatView {
    /**
     * Creates the combat facet of a unit: a {@link StandardCombatView} instance over the game's combat system.
     *
     * @param game the game of the unit
     * @param unit the unit
     * @return the created {@link StandardCombatView} instance, or {@code null} for a game without combat system
     */
    static @Nullable CombatView create(@NotNull Game game, @NotNull Unit unit) {
        CombatSystem combat = game.findSystem(CombatSystem.KEY);

        return combat != null ? new StandardCombatView(game, unit, combat) : null;
    }

    private static int toWholePoints(int points) {
        return (int) (((long) points + FixedPointUtils.ONE - 1) >> FixedPointUtils.FRACTION_BITS);
    }


    private final @NotNull Game game;
    private final @NotNull Unit unit;

    private final @NotNull CombatSystem combat;
    private final @NotNull OrderSystem orders;
    private final @NotNull TypeTable<UnitType> unitTypes;

    private StandardCombatView(@NotNull Game game, @NotNull Unit unit, @NotNull CombatSystem combat) {
        this.game = game;
        this.unit = unit;

        this.combat    = combat;
        this.orders    = game.getSystem(OrderSystem.KEY);
        this.unitTypes = game.getContent().getTable(UnitType.KIND);
    }

    /**
     * @return {@code true} if the unit has a type, {@code false} for a free pool slot
     */
    @Override
    public boolean isPresent() {
        return this.unit.getType() != null;
    }

    /**
     * @return the hit points in whole points
     */
    @Override
    public int getHitPoints() {
        return toWholePoints(this.combat.getHitPoints(this.unit));
    }

    /**
     * @return the hit points at full health in whole points, {@code 0} for a unit without hit points
     */
    @Override
    public int getMaximumHitPoints() {
        return toWholePoints(this.combat.getMaximumHitPoints(this.unit));
    }

    /**
     * Returns the number of damage layers of the unit, for a bar each: the layers of its type in chain order ({@link DamageLayer}).
     *
     * @return the number of damage layers
     */
    @Override
    public int getDamageLayerCount() {
        return this.getDamageLayers().size();
    }

    /**
     * Returns the name of a damage layer, which its bar shows.
     *
     * @param layer the index of the layer, {@code 0} up to the layer count excluded
     * @return the name of the layer
     * @throws IndexOutOfBoundsException if the unit has no such layer
     */
    @Override
    public @NotNull String getDamageLayerName(int layer) {
        return this.getDamageLayer(layer).getName();
    }

    /**
     * Returns the points a damage layer holds now.
     *
     * @param layer the index of the layer, {@code 0} up to the layer count excluded
     * @return the points in whole points
     * @throws IndexOutOfBoundsException if the unit has no such layer
     */
    @Override
    public int getDamageLayerPoints(int layer) {
        return toWholePoints(this.getDamageLayer(layer).getPoints(this.game, this.unit));
    }

    /**
     * Returns the points a damage layer holds when it is full.
     *
     * @param layer the index of the layer, {@code 0} up to the layer count excluded
     * @return the points in whole points, {@code 0} if the unit's type has none of the layer
     * @throws IndexOutOfBoundsException if the unit has no such layer
     */
    @Override
    public int getMaximumDamageLayerPoints(int layer) {
        return toWholePoints(this.getDamageLayer(layer).getMaximumPoints(this.game, this.unit));
    }

    /**
     * @return the armour of the unit's type in its type table, {@code 0} for a free pool slot
     */
    @Override
    public int getArmor() {
        UnitType type = this.unit.getType();

        return type != null ? this.unitTypes.get(UnitProperties.ARMOR, type) : 0;
    }

    /**
     * @return the damage of one attack of the weapon of the unit's first mount, {@code 0} for a unit without weapon
     */
    @Override
    public int getWeaponDamage() {
        WeaponType weapon = this.combat.getMountCount(this.unit) > 0 ? this.combat.getWeapon(this.unit, 0) : null;

        return weapon != null ? this.game.getContent().getTable(WeaponType.KIND).get(WeaponProperties.DAMAGE, weapon) : 0;
    }

    /**
     * @return the number of units the unit killed
     */
    @Override
    public int getKillCount() {
        return this.combat.getKillCount(this.unit);
    }

    /**
     * @return {@code true} if the unit attacks its order's target in its range, {@code false} otherwise
     */
    @Override
    public boolean isAttacking() {
        Unit target = this.orders.getOrderTargetUnit(this.unit);

        return target != null && target.getType() != null && this.combat.canAttack(this.unit, target) && this.combat.isInRange(this.unit, target);
    }

    private @NotNull List<@NotNull DamageLayer> getDamageLayers() {
        UnitType type = this.unit.getType();

        return type != null ? this.game.getContent().getDefinition().getRules().getDamageLayers(type) : List.of();
    }

    private @NotNull DamageLayer getDamageLayer(int layer) {
        List<DamageLayer> layers = this.getDamageLayers();

        if (layer < 0 || layer >= layers.size()) {
            throw Exceptions.newIndexOutOfBoundsException("No damage layer {0}; the unit has {1}.", layer, layers.size());
        }

        return layers.get(layer);
    }
}
