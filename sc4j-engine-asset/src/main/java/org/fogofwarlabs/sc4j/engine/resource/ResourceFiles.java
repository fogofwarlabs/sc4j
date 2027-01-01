package org.fogofwarlabs.sc4j.engine.resource;

import org.fogofwarlabs.sc4j.base.permission.OpenToMods;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Reads the files that resources are stored in: a folder, an archive or any file system of a mod's own format. A
 * {@link ResourceLoader} reads its resource through it; what a path looks like is up to the implementation.
 * <p>
 * A file is read whole ({@link #read}) or from any offset ({@link #open}). The default {@link #open} reads the whole file and serves it from
 * memory; files that can seek override it.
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
    @OpenToMods("The packs of the mod.")
    byte @NotNull [] read(@NotNull String path) throws IOException;

    /**
     * Opens one file for reads from any offset. The default implementation reads the whole file ({@link #read}) and serves it from memory.
     * The opened file reads only while these files stay open; after they close, {@link ResourceInput#openChannel} may throw {@link IOException}.
     *
     * @param path the path of the file
     * @return the opened file
     * @throws IOException if the path is invalid, there is no such file or it cannot be read
     */
    @OpenToMods("The packs of the mod.")
    default @NotNull ResourceInput open(@NotNull String path) throws IOException {
        return ResourceInput.of(this.read(path));
    }
}
