package org.fogofwarlabs.sc4j.engine.map.format.json;

import org.fogofwarlabs.sc4j.engine.map.MapDataKey;
import org.fogofwarlabs.sc4j.engine.map.RectangleRegion;
import org.fogofwarlabs.sc4j.engine.trigger.Trigger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Holds the data of the engine map format beyond the engine map model, stored under {@link #KEY}: the tileset name, the named locations and
 * the triggers. Tile codes are the values of the terrain's tile layer ({@link org.fogofwarlabs.sc4j.engine.terrain.TerrainLayerKey#TILE}).
 */
public final class StandardMapData {
    /**
     * The key of the data of the engine map format in a map ({@link org.fogofwarlabs.sc4j.engine.map.MapModel#find}).
     */
    public static final @NotNull MapDataKey<StandardMapData> KEY = MapDataKey.of("sc4j:standard-map-data", StandardMapData.class);

    private final @NotNull String tilesetName;
    private final @NotNull List<@NotNull RectangleRegion> locations;
    private final @NotNull List<@NotNull Trigger> triggers;

    /**
     * Creates a {@link StandardMapData} instance.
     *
     * @param tilesetName the name of the tileset graphics
     * @param locations   the named locations in map order, copied
     * @param triggers    the triggers in map order, copied
     */
    public StandardMapData(@NotNull String tilesetName, @NotNull List<@NotNull RectangleRegion> locations, @NotNull List<@NotNull Trigger> triggers) {
        this.tilesetName = tilesetName;
        this.locations   = List.copyOf(locations);
        this.triggers    = List.copyOf(triggers);
    }

    /**
     * @return the name of the tileset graphics
     */
    public @NotNull String getTilesetName() {
        return this.tilesetName;
    }

    /**
     * @return the named locations in map order, unmodifiable
     */
    public @NotNull List<@NotNull RectangleRegion> getLocations() {
        return this.locations;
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
}
