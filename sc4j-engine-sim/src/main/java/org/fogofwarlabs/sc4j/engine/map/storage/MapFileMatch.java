package org.fogofwarlabs.sc4j.engine.map.storage;

import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Tells whether a file of the map folders holds a wanted map by its contents ({@link MapFolders#findFile}), such as the digest of a
 * {@link org.fogofwarlabs.sc4j.engine.game.MapReference}.
 */
@FunctionalInterface
public interface MapFileMatch {
    /**
     * Checks whether a file holds the wanted map.
     *
     * @param file the file
     * @return {@code true} if the file holds the wanted map, {@code false} otherwise
     * @throws IOException if the file cannot be read; the search then skips it
     */
    boolean matches(@NotNull LocalFile file) throws IOException;
}
