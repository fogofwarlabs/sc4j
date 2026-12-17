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
