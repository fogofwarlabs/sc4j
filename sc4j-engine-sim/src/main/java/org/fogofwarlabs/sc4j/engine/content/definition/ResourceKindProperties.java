package org.fogofwarlabs.sc4j.engine.content.definition;

import org.fogofwarlabs.sc4j.engine.content.property.IntProperty;
import org.fogofwarlabs.sc4j.engine.content.property.TypeProperty;
import org.fogofwarlabs.sc4j.engine.content.type.ResourceKind;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Declares the engine properties of the resource kinds ({@link ResourceKind#KIND}), which every content registers in the order of
 * {@link #getProperties()}: the harvest rates of the kind, which a worker type may change ({@link UnitProperties#GATHER_AMOUNTS}).
 */
public final class ResourceKindProperties {
    /**
     * The amount a worker carries from one gathering trip; {@code 1} by default.
     */
    public static final @NotNull IntProperty GATHER_AMOUNT = new IntProperty("gatherAmount", 1);
    /**
     * The ticks one gathering trip takes at the container; {@code 1} by default.
     */
    public static final @NotNull IntProperty GATHER_TIME = new IntProperty("gatherTime", 1);

    private static final @NotNull List<@NotNull TypeProperty<?>> PROPERTIES = List.of(GATHER_AMOUNT, GATHER_TIME);

    /**
     * @return the engine properties of the kind in registration order
     */
    public static @NotNull List<@NotNull TypeProperty<?>> getProperties() {
        return PROPERTIES;
    }

    private ResourceKindProperties() {
    }
}
