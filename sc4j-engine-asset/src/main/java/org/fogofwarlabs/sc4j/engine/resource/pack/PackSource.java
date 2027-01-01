package org.fogofwarlabs.sc4j.engine.resource.pack;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.base.permission.OpenToMods;
import org.fogofwarlabs.sc4j.engine.resource.ResourceFiles;
import org.fogofwarlabs.sc4j.engine.resource.ResourceInput;
import org.jetbrains.annotations.NotNull;

import java.io.Closeable;
import java.io.IOException;

/**
 * Reads the files of an engine standard data pack, from a folder, a zip archive or the resources of a class loader. A pack path uses
 * {@code /} separators, is relative to the pack root and never leaves it.
 * <p>
 * An opened file ({@link #open}) reads from any offset. A folder file and a stored (uncompressed) entry of a zip archive or jar seek to the
 * offset; a compressed entry is decompressed in order from its start up to the offset, so reads of parts of a big file are fast only when
 * the archive stores it uncompressed. How a file is stored is up to the pack.
 */
public sealed interface PackSource extends ResourceFiles, Closeable permits FolderPackSource, ZipPackSource, ResourcePackSource {
    /**
     * Opens the files of a pack folder.
     *
     * @param folder the pack folder
     * @return the opened source; the caller closes it
     */
    static @NotNull PackSource open(@NotNull LocalFolder folder) {
        return new FolderPackSource(folder);
    }

    /**
     * Opens the files of a pack in a zip archive.
     *
     * @param archive the zip archive, whose root is the pack root
     * @return the opened source; the caller closes it
     * @throws IOException if the archive cannot be opened
     */
    @OpenToMods("Uses LocalFile of the run.")
    static @NotNull PackSource open(@NotNull LocalFile archive) throws IOException {
        return new ZipPackSource(archive);
    }

    /**
     * Opens the files of a pack in the resources of a class loader, such as a pack a mod ships in its own jar.
     *
     * @param loader the class loader whose resources hold the pack, for a mod the class loader of its classes
     * @param root   the resource path of the pack root, without leading or trailing {@code /}
     * @return the opened source
     * @throws IOException if the root is invalid
     */
    static @NotNull PackSource openResources(@NotNull ClassLoader loader, @NotNull String root) throws IOException {
        return new ResourcePackSource(loader, root);
    }

    /**
     * Joins a path relative to the folder of another pack path, such as the picture of a sprite sheet definition.
     *
     * @param definitionPath the pack path of the file that names the other one
     * @param relativePath   the path relative to that file's folder
     * @return the pack path
     * @throws IOException if the joined path leaves the pack
     */
    static @NotNull String resolveSibling(@NotNull String definitionPath, @NotNull String relativePath) throws IOException {
        int separator = definitionPath.lastIndexOf('/');

        return checkPath(separator < 0 ? relativePath : definitionPath.substring(0, separator + 1) + relativePath);
    }

    /**
     * Checks a pack path.
     *
     * @param path the pack path
     * @return the path
     * @throws IOException if the path is empty, absolute, uses {@code \} or {@code :} or has an empty, {@code .} or {@code ..} segment
     */
    static @NotNull String checkPath(@NotNull String path) throws IOException {
        if (path.isEmpty() || path.indexOf('\\') >= 0 || path.indexOf(':') >= 0) {
            throw Exceptions.newIOException("Invalid pack path: {0}", path);
        }

        for (String segment : path.split("/", -1)) {
            if (segment.isEmpty() || segment.equals(".") || segment.equals("..")) {
                throw Exceptions.newIOException("Invalid pack path: {0}", path);
            }
        }

        return path;
    }

    /**
     * @return the location of the pack, for diagnostics
     */
    @Override
    @NotNull String getLocation();

    /**
     * Reads one file of the pack.
     *
     * @param path the pack path
     * @return the file contents, in a new array the caller owns
     * @throws IOException if the path is invalid, the pack has no such file or it cannot be read
     */
    @OpenToMods("The pack it was opened for.")
    @Override
    byte @NotNull [] read(@NotNull String path) throws IOException;

    /**
     * Opens one file of the pack for reads from any offset.
     *
     * @param path the pack path
     * @return the opened file
     * @throws IOException if the path is invalid, the pack has no such file or it cannot be read
     */
    @OpenToMods("The pack it was opened for.")
    @Override
    @NotNull ResourceInput open(@NotNull String path) throws IOException;
}
