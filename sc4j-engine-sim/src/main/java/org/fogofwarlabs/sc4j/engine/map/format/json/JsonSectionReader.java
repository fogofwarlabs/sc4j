package org.fogofwarlabs.sc4j.engine.map.format.json;

import org.fogofwarlabs.sc4j.engine.content.property.PropertyReadContext;
import org.fogofwarlabs.sc4j.engine.map.MapModel;
import org.fogofwarlabs.sc4j.engine.terrain.TerrainGrid;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Reads one mod section of a map of the engine map format into the map being built; registered with its {@link JsonSectionWriter} by field
 * name in {@link JsonMapSections}.
 * <p>
 * The reader runs after the engine fields and before the triggers are read: it may store its data in the map ({@link MapModel.Builder#set}),
 * where the readers of the conditions, actions and player selectors find it ({@link JsonTriggerFieldReader#findMapData}), and change the terrain,
 * which is not sealed yet, such as the passability under a decoration ({@link TerrainGrid#setPassable}, {@link TerrainGrid#setBuildable}).
 */
@FunctionalInterface
public interface JsonSectionReader {
    /**
     * Reads a section.
     *
     * @param value    the parsed JSON value of the section
     * @param location the location of the section, for diagnostics
     * @param terrain  the map's terrain, not sealed
     * @param map      the builder of the map
     * @param types    resolves the content ids the section names
     * @throws IOException if the section is malformed
     */
    void read(@NotNull Object value, @NotNull String location, @NotNull TerrainGrid terrain, MapModel.@NotNull Builder map,
              @NotNull PropertyReadContext types) throws IOException;
}
