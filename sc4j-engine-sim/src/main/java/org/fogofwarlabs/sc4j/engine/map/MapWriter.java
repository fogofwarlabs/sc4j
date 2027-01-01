package org.fogofwarlabs.sc4j.engine.map;

import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Writes the engine map model as a map file of a mod's map format; the counterpart of {@link MapLoader}.
 */
@FunctionalInterface
public interface MapWriter {
    /**
     * Writes a map file.
     *
     * @param map  the map
     * @param file the map file, replaced if it exists
     * @throws IOException if the file cannot be written or the format cannot hold the map
     */
    void write(@NotNull MapModel map, @NotNull LocalFile file) throws IOException;
}
