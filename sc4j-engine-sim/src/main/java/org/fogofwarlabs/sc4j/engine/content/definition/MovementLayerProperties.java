package org.fogofwarlabs.sc4j.engine.content.definition;

import org.fogofwarlabs.sc4j.engine.content.property.BooleanProperty;
import org.fogofwarlabs.sc4j.engine.content.property.TypeProperty;
import org.fogofwarlabs.sc4j.engine.content.type.MovementLayer;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Declares the engine properties of the movement layers ({@link MovementLayer#KIND}), which every content registers in the order of
 * {@link #getProperties()}. The movement, pathfinding and collision systems read them for the layer of each unit type.
 */
public final class MovementLayerProperties {
    /**
     * Whether units on the layer find paths around the terrain and the structures of the layer; {@code true} by default. Units on a layer
     * without pathing move straight to their destination.
     */
    public static final @NotNull BooleanProperty PATHING = new BooleanProperty("pathing", true);
    /**
     * Whether units on the layer collide: they push and block the other units of the layer, and the structures of the layer block them;
     * {@code true} by default. Units on different layers never collide.
     */
    public static final @NotNull BooleanProperty COLLISION = new BooleanProperty("collision", true);

    private static final @NotNull List<@NotNull TypeProperty<?>> PROPERTIES = List.of(PATHING, COLLISION);

    /**
     * @return the engine properties of the kind in registration order
     */
    public static @NotNull List<@NotNull TypeProperty<?>> getProperties() {
        return PROPERTIES;
    }

    private MovementLayerProperties() {
    }
}
