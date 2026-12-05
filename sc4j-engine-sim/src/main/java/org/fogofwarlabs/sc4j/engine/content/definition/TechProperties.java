package org.fogofwarlabs.sc4j.engine.content.definition;

import org.fogofwarlabs.sc4j.engine.content.property.CostProperty;
import org.fogofwarlabs.sc4j.engine.content.property.IntProperty;
import org.fogofwarlabs.sc4j.engine.content.property.ReferenceProperty;
import org.fogofwarlabs.sc4j.engine.content.property.TypeProperty;
import org.fogofwarlabs.sc4j.engine.content.type.Faction;
import org.fogofwarlabs.sc4j.engine.content.type.TechType;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Declares the engine properties of the tech types ({@link TechType#KIND}), which every content registers in the order of
 * {@link #getProperties()}. A data file names each property by its name; a mod adds its own properties to the kind through the content registry.
 */
public final class TechProperties {
    /**
     * The faction that researches the tech; none by default.
     */
    public static final @NotNull ReferenceProperty<Faction> FACTION = new ReferenceProperty<>("faction", Faction.KIND);
    /**
     * The research cost.
     */
    public static final @NotNull CostProperty COST = new CostProperty("cost");
    /**
     * The research time in ticks.
     */
    public static final @NotNull IntProperty RESEARCH_TIME = new IntProperty("researchTime");

    private static final @NotNull List<@NotNull TypeProperty<?>> PROPERTIES = List.of(FACTION, COST, RESEARCH_TIME);

    /**
     * @return the engine properties of the kind in registration order
     */
    public static @NotNull List<@NotNull TypeProperty<?>> getProperties() {
        return PROPERTIES;
    }

    private TechProperties() {
    }
}
