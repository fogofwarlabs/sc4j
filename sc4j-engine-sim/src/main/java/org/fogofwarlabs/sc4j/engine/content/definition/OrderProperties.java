package org.fogofwarlabs.sc4j.engine.content.definition;

import org.fogofwarlabs.sc4j.engine.content.property.BooleanProperty;
import org.fogofwarlabs.sc4j.engine.content.property.ConstantProperty;
import org.fogofwarlabs.sc4j.engine.content.property.TypeProperty;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.content.value.OrderTargetKind;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Declares the engine properties of the order types ({@link OrderType#KIND}), which every content registers in the order of
 * {@link #getProperties()}. A data file names each property by its name; a mod adds its own properties to the kind through the content registry.
 * The order validator of the order system reads them when a player or a computer player gives an order.
 */
public final class OrderProperties {
    /**
     * Whether another order may replace the order while it is a unit's current order; a queued order may always follow it.
     */
    public static final @NotNull BooleanProperty INTERRUPTIBLE = new BooleanProperty("interruptible", true);
    /**
     * Whether the order may be queued after a unit's orders.
     */
    public static final @NotNull BooleanProperty QUEUEABLE = new BooleanProperty("queueable", true);
    /**
     * What the order is aimed at ({@link OrderTargetKind}); a data file writes the kind by its name, such as {@code "point"}.
     */
    public static final @NotNull ConstantProperty<OrderTargetKind> TARGET_KIND = new ConstantProperty<>("targetKind", OrderTargetKind.POINT_OR_UNIT,
                                                                                                        OrderTargetKind::readJson);

    private static final @NotNull List<@NotNull TypeProperty<?>> PROPERTIES = List.of(INTERRUPTIBLE, QUEUEABLE, TARGET_KIND);

    /**
     * @return the engine properties of the kind in registration order
     */
    public static @NotNull List<@NotNull TypeProperty<?>> getProperties() {
        return PROPERTIES;
    }

    private OrderProperties() {
    }
}
