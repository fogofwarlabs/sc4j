package org.fogofwarlabs.sc4j.engine.content.definition;

import org.fogofwarlabs.sc4j.engine.ability.AbilitySystem;
import org.fogofwarlabs.sc4j.engine.content.property.BooleanProperty;
import org.fogofwarlabs.sc4j.engine.content.property.ConstantProperty;
import org.fogofwarlabs.sc4j.engine.content.property.TypeProperty;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.content.value.OrderTargetKind;
import org.fogofwarlabs.sc4j.engine.rules.combat.TargetFilter;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Declares the engine properties of the order types ({@link OrderType#KIND}), which every content registers in the order of
 * {@link #getProperties()}.
 */
public final class OrderProperties {
    /**
     * Whether another order may replace the order while it is a unit's current order; {@code true} by default. A queued order may always
     * follow it.
     */
    public static final @NotNull BooleanProperty INTERRUPTIBLE = new BooleanProperty("interruptible", true);
    /**
     * Whether the order may be queued after a unit's orders; {@code true} by default.
     */
    public static final @NotNull BooleanProperty QUEUEABLE = new BooleanProperty("queueable", true);
    /**
     * What the order is aimed at ({@link OrderTargetKind}); {@link OrderTargetKind#POINT_OR_UNIT} by default. A data file writes the kind by
     * its name, such as {@code "point"}.
     */
    public static final @NotNull ConstantProperty<OrderTargetKind> TARGET_KIND = new ConstantProperty<>("targetKind", OrderTargetKind.POINT_OR_UNIT,
                                                                                                        OrderTargetKind::readJson);
    /**
     * The energy a unit spends to use the order as an ability ({@link AbilitySystem}), in whole points, a constant; {@code 0} by default.
     */
    public static final @NotNull ConstantProperty<Integer> ENERGY_COST = new ConstantProperty<>("energyCost", 0, UnitProperties::readAmount);
    /**
     * The ticks after a use of the order as an ability before the same unit may use it again, a constant; {@code 0} by default.
     */
    public static final @NotNull ConstantProperty<Integer> COOLDOWN = new ConstantProperty<>("cooldown", 0, UnitProperties::readAmount);
    /**
     * The largest distance in world units at which a unit uses the order as an ability, a constant; {@code 0} by default. The distance is the gap
     * between the bounds of the unit and of a target unit, or the distance from the unit's position to a target point.
     */
    public static final @NotNull ConstantProperty<Integer> CAST_RANGE = new ConstantProperty<>("castRange", 0, UnitProperties::readAmount);
    /**
     * The units the order may be aimed at and takes effect on as an ability ({@link TargetFilter#readJson}), a constant; any enemy unit by default
     * ({@link TargetFilter#ANY}, which lists no relations). The relations of the filter are those of a unit's owner to the owner of the unit that
     * uses the ability; a filter without relations selects enemies.
     */
    public static final @NotNull ConstantProperty<TargetFilter> TARGETS = new ConstantProperty<>("targets", TargetFilter.ANY, TargetFilter::readJson);

    private static final @NotNull List<@NotNull TypeProperty<?>> PROPERTIES = List.of(INTERRUPTIBLE, QUEUEABLE, TARGET_KIND, ENERGY_COST, COOLDOWN,
                                                                                      CAST_RANGE, TARGETS);

    /**
     * @return the engine properties of the kind in registration order
     */
    public static @NotNull List<@NotNull TypeProperty<?>> getProperties() {
        return PROPERTIES;
    }

    private OrderProperties() {
    }
}
