package org.fogofwarlabs.sc4j.engine.content.definition;

import org.fogofwarlabs.sc4j.engine.content.property.ReferenceListProperty;
import org.fogofwarlabs.sc4j.engine.content.property.ReferenceProperty;
import org.fogofwarlabs.sc4j.engine.content.property.TypeProperty;
import org.fogofwarlabs.sc4j.engine.content.type.Faction;
import org.fogofwarlabs.sc4j.engine.content.type.ResourceKind;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Declares the engine properties of the factions ({@link Faction#KIND}), which every content registers in the order of
 * {@link #getProperties()}. A data file names each property by its name; a mod adds its own properties to the kind through the content registry.
 */
public final class FactionProperties {
    /**
     * The worker unit type of the faction; none by default.
     */
    public static final @NotNull ReferenceProperty<UnitType> WORKER = new ReferenceProperty<>("worker", UnitType.KIND);
    /**
     * The town hall a player of the faction starts with; none by default.
     */
    public static final @NotNull ReferenceProperty<UnitType> TOWN_HALL = new ReferenceProperty<>("townHall", UnitType.KIND);
    /**
     * The unit type a computer player of the faction builds for more capacity; none by default.
     */
    public static final @NotNull ReferenceProperty<UnitType> CAPACITY_PROVIDER = new ReferenceProperty<>("capacityProvider", UnitType.KIND);
    /**
     * The resource kinds the faction gathers, a constant list.
     */
    public static final @NotNull ReferenceListProperty<ResourceKind> RESOURCE_KINDS = new ReferenceListProperty<>("resourceKinds", ResourceKind.KIND);
    /**
     * The units a player of the faction starts with beside the town hall, a constant list.
     */
    public static final @NotNull ReferenceListProperty<UnitType> START_UNITS = new ReferenceListProperty<>("startUnits", UnitType.KIND);

    private static final @NotNull List<@NotNull TypeProperty<?>> PROPERTIES = List.of(WORKER, TOWN_HALL, CAPACITY_PROVIDER, RESOURCE_KINDS,
                                                                                      START_UNITS);

    /**
     * @return the engine properties of the kind in registration order
     */
    public static @NotNull List<@NotNull TypeProperty<?>> getProperties() {
        return PROPERTIES;
    }

    private FactionProperties() {
    }
}
