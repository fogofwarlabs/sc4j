package org.fogofwarlabs.sc4j.engine.content.definition;

import org.fogofwarlabs.sc4j.engine.content.property.BooleanProperty;
import org.fogofwarlabs.sc4j.engine.content.property.TypeProperty;
import org.fogofwarlabs.sc4j.engine.content.type.CapacityKind;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Declares the engine properties of the capacity kinds ({@link CapacityKind#KIND}), which every content registers in the order of
 * {@link #getProperties()}. The economy system reads them from the definitions when it is attached.
 */
public final class CapacityKindProperties {
    /**
     * Whether a player has the capacity of the kind once per faction: the units of a faction provide and use only the capacity of their
     * faction; {@code false} by default, one capacity for all the player's units.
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
