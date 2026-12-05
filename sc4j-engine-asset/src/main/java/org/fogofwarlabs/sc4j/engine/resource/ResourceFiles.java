package org.fogofwarlabs.sc4j.engine.resource;

import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Reads the files that resources are stored in: a folder, an archive or any file system of a mod's own format. A
 * {@link ResourceLoader} reads its resource through it; what a path looks like is up to the implementation.
 */
public interface ResourceFiles {
    /**
     * @return the location of the files, for diagnostics
     */
    @NotNull String getLocation();

    /**
     * Reads one file.
     *
     * @param path the path of the file
     * @return the file contents
     * @throws IOException if the path is invalid, there is no such file or it cannot be read
     */
    byte @NotNull [] read(@NotNull String path) throws IOException;
}
