package org.fogofwarlabs.sc4j.engine.map.format.json;

import org.fogofwarlabs.sc4j.engine.map.MapDataKey;
import org.fogofwarlabs.sc4j.engine.map.RectangleRegion;
import org.fogofwarlabs.sc4j.engine.trigger.Trigger;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerVariable;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Holds the data of the engine map format beyond the engine map model, stored under {@link #KEY}: the tileset name, the legend of the tile
 * codes, the named locations, the trigger variables and the triggers. Tile codes are the values of the terrain's tile layer
 * ({@link org.fogofwarlabs.sc4j.engine.terrain.TerrainLayerKey#TILE}).
 * <p>
 * The legend is the terrain each tile code gives its tiles before the mod sections change the terrain. {@link JsonMapWriter} writes this
 * legend, and the sections that changed the terrain, such as under decorations, change it again when the map is read. A map without a legend
 * takes its legend from the terrain when it is written.
 */
public final class StandardMapData {
    /**
     * The key of the data of the engine map format in a map ({@link org.fogofwarlabs.sc4j.engine.map.MapModel#find}).
     */
    public static final @NotNull MapDataKey<StandardMapData> KEY = MapDataKey.of("sc4j:standard-map-data", StandardMapData.class);

    private final @NotNull String tilesetName;
    private final @NotNull Map<@NotNull Character, @NotNull StandardMapTile> legend;
    private final @NotNull List<@NotNull RectangleRegion> locations;
    private final @NotNull List<@NotNull TriggerVariable> variables;
    private final @NotNull List<@NotNull Trigger> triggers;

    /**
     * Creates a {@link StandardMapData} instance without a legend.
     *
     * @param tilesetName the name of the tileset graphics
     * @param locations   the named locations in map order, copied
     * @param variables   the trigger variables in map order, copied
     * @param triggers    the triggers in map order, copied
     */
    public StandardMapData(@NotNull String tilesetName, @NotNull List<@NotNull RectangleRegion> locations,
                           @NotNull List<@NotNull TriggerVariable> variables, @NotNull List<@NotNull Trigger> triggers) {
        this(tilesetName, Map.of(), locations, variables, triggers);
    }

    /**
     * Creates a {@link StandardMapData} instance.
     *
     * @param tilesetName the name of the tileset graphics
     * @param legend      the terrain of each tile code in legend order, copied; empty for a map without a legend
     * @param locations   the named locations in map order, copied
     * @param variables   the trigger variables in map order, copied
     * @param triggers    the triggers in map order, copied
     */
    public StandardMapData(@NotNull String tilesetName, @NotNull Map<@NotNull Character, @NotNull StandardMapTile> legend,
                           @NotNull List<@NotNull RectangleRegion> locations, @NotNull List<@NotNull TriggerVariable> variables,
                           @NotNull List<@NotNull Trigger> triggers) {
        this.tilesetName = tilesetName;
        this.legend      = Collections.unmodifiableMap(new LinkedHashMap<>(legend));
        this.locations   = List.copyOf(locations);
        this.variables   = List.copyOf(variables);
        this.triggers    = List.copyOf(triggers);
    }

    /**
     * @return the name of the tileset graphics
     */
    public @NotNull String getTilesetName() {
        return this.tilesetName;
    }

    /**
     * @return the terrain of each tile code in legend order, unmodifiable; empty for a map without a legend
     */
    public @NotNull Map<@NotNull Character, @NotNull StandardMapTile> getLegend() {
        return this.legend;
    }

    /**
     * @return the named locations in map order, unmodifiable
     */
    public @NotNull List<@NotNull RectangleRegion> getLocations() {
        return this.locations;
    }

    /**
     * @return the trigger variables in map order, unmodifiable
     */
    public @NotNull List<@NotNull TriggerVariable> getVariables() {
        return this.variables;
    }

    /**
     * @return the triggers in map order, unmodifiable
     */
    public @NotNull List<@NotNull Trigger> getTriggers() {
        return this.triggers;
    }


    /**
     * Finds a named location.
     *
     * @param name the location name
     * @return the location, or {@code null} if the map has none of the name
     */
    public @Nullable RectangleRegion findLocation(@NotNull String name) {
        for (RectangleRegion location : this.locations) {
            if (location.getName().equals(name)) {
                return location;
            }
        }

        return null;
    }

    /**
     * Finds a trigger variable.
     *
     * @param name the variable name
     * @return the variable, or {@code null} if the map has none of the name
     */
    public @Nullable TriggerVariable findVariable(@NotNull String name) {
        for (TriggerVariable variable : this.variables) {
            if (variable.getName().equals(name)) {
                return variable;
            }
        }

        return null;
    }

    /**
     * Creates a copy of this data with other triggers.
     *
     * @param triggers the triggers in map order, copied
     * @return a copy of this data with the triggers
     */
    public @NotNull StandardMapData withTriggers(@NotNull List<@NotNull Trigger> triggers) {
        return new StandardMapData(this.tilesetName, this.legend, this.locations, this.variables, triggers);
    }
}
