package org.fogofwarlabs.sc4j.engine.map.format.json;

import org.fogofwarlabs.sc4j.engine.map.MapModel;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Writes one mod section of a map of the engine map format from the map; registered with its {@link JsonSectionReader} by field name in
 * {@link JsonMapSections}.
 */
@FunctionalInterface
public interface JsonSectionWriter {
    /**
     * Writes a section.
     *
     * @param map the map
     * @return the JSON value of the section in the forms of {@link org.fogofwarlabs.sc4j.base.json.JsonWriterUtils}, or {@code null} to leave the field out
     * @throws IOException if the map's data cannot be written in the section
     */
    @Nullable Object write(@NotNull MapModel map) throws IOException;
}
