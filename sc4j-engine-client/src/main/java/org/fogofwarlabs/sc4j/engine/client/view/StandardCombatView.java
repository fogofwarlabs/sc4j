package org.fogofwarlabs.sc4j.engine.client.view;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.combat.CombatSystem;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.WeaponProperties;
import org.fogofwarlabs.sc4j.engine.content.table.TypeTable;
import org.fogofwarlabs.sc4j.engine.content.type.Stat;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.content.type.WeaponType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.math.FixedPointUtils;
import org.fogofwarlabs.sc4j.engine.order.OrderSystem;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.rules.ContentRules;
import org.fogofwarlabs.sc4j.engine.rules.combat.DamageLayer;
import org.fogofwarlabs.sc4j.engine.rules.combat.WeaponMount;
import org.fogofwarlabs.sc4j.engine.rules.modifier.StatQuery;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Reads the combat facet of a unit as the engine default {@link CombatView}, through the game's {@link CombatSystem}, the content's damage layers
 * and the unit type table.
 */
public class StandardCombatView implements CombatView {
    /**
     * Creates a {@link StandardCombatView} instance for a unit.
     *
     * @param game the game of the unit
     * @param unit the unit
     * @return the created {@link StandardCombatView} instance, or {@code null} if the game has no combat system
     */
    public static @Nullable CombatView create(@NotNull Game game, @NotNull Unit unit) {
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
    private final @NotNull ContentRules rules;
    private final @NotNull StatQuery<UnitType> armorQuery;

    /**
     * Creates a {@link StandardCombatView} instance for a unit.
     *
     * @param game   the game of the unit
     * @param unit   the unit
     * @param combat the combat system of the game
     */
    protected StandardCombatView(@NotNull Game game, @NotNull Unit unit, @NotNull CombatSystem combat) {
        this.game = game;
        this.unit = unit;

        this.combat     = combat;
        this.orders     = game.getSystem(OrderSystem.KEY);
        this.unitTypes  = game.getContent().getTable(UnitType.KIND);
        this.rules      = game.getContent().getDefinition().getRules();
        this.armorQuery = new StatQuery<>(game);
    }

    /**
     * @return {@code true} if the unit has a type, {@code false} for a free pool slot
     */
    @Override
    public boolean isPresent() {
        return this.unit.findType() != null;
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
     * Returns the number of damage layers of the unit, indexed in the chain order of its type ({@link DamageLayer}).
     *
     * @return the number of damage layers
     */
    @Override
    public int getDamageLayerCount() {
        return this.getDamageLayers().size();
    }

    /**
     * Returns the name of a damage layer.
     *
     * @param layer the layer index, from {@code 0} to the layer count exclusive
     * @return the name of the layer
     * @throws IndexOutOfBoundsException if the unit has no such layer
     */
    @Override
    public @NotNull String getDamageLayerName(int layer) {
        return this.getDamageLayer(layer).getName();
    }

    /**
     * Returns the points a damage layer holds.
     *
     * @param layer the layer index, from {@code 0} to the layer count exclusive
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
     * @param layer the layer index, from {@code 0} to the layer count exclusive
     * @return the points in whole points, {@code 0} if the unit's type has none of the layer
     * @throws IndexOutOfBoundsException if the unit has no such layer
     */
    @Override
    public int getMaximumDamageLayerPoints(int layer) {
        return toWholePoints(this.getDamageLayer(layer).getMaximumPoints(this.game, this.unit));
    }

    /**
     * @return the armour of the unit's type after its owner's {@link Stat#ARMOR} modifiers, {@code 0} for a free pool slot
     */
    @Override
    public int getArmor() {
        UnitType type = this.unit.findType();
        Player owner = this.unit.findOwner();

        if (type == null) {
            return 0;
        }

        int armor = this.unitTypes.get(UnitProperties.ARMOR, type);

        return owner != null ? this.rules.apply(Stat.ARMOR, this.armorQuery.set(owner, type, type, this.unit), armor) : armor;
    }

    /**
     * @return the damage of one attack of the weapon of the unit's first mount, {@code 0} for a unit without weapon
     */
    @Override
    public int getWeaponDamage() {
        List<WeaponMount> mounts = this.combat.getMounts(this.unit);
        WeaponType weapon = !mounts.isEmpty() ? mounts.get(0).getWeapon() : null;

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
        Unit target = this.orders.findOrderTargetUnit(this.unit);

        return target != null && target.findType() != null && this.combat.canAttack(this.unit, target) && this.combat.isInRange(this.unit, target);
    }

    private @NotNull List<@NotNull DamageLayer> getDamageLayers() {
        UnitType type = this.unit.findType();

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
