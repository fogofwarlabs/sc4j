package org.fogofwarlabs.sc4j.engine.content.definition;

import org.fogofwarlabs.sc4j.engine.content.property.BooleanProperty;
import org.fogofwarlabs.sc4j.engine.content.property.TypeProperty;
import org.fogofwarlabs.sc4j.engine.content.type.CapacityKind;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Declares the engine properties of the capacity kinds ({@link CapacityKind#KIND}), which every content registers in the order of
 * {@link #getProperties()}.
 */
public final class CapacityKindProperties {
    /**
     * Whether a player has the capacity of the kind once per faction, provided and used only by the units of that faction; {@code false}
     * by default.
     */
    public static final @NotNull BooleanProperty PER_FACTION = new BooleanProperty("perFaction", false);

    private static final @NotNull List<@NotNull TypeProperty<?>> PROPERTIES = List.of(PER_FACTION);

    /**
     * @return the engine properties of the kind in registration order
     */
    public static @NotNull List<@NotNull TypeProperty<?>> getProperties() {
        return PROPERTIES;
    }

    private CapacityKindProperties() {
    }
}
