package org.fogofwarlabs.sc4j.install;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;

/**
 * Resolves relative paths inside a folder, so that a path a mod or a manifest names can never leave the folder it belongs to.
 */
public final class FolderPathUtils {
    /**
     * Resolves a relative path inside a folder.
     *
     * @param folder       the absolute, normalized folder
     * @param relativePath the relative path with {@code /} separators, such as {@code replays/last-game.sc4r}
     * @return the absolute, normalized path inside the folder, or the folder itself for an empty path
     * @throws IllegalArgumentException if the path is absolute, invalid or leaves the folder
     */
    public static @NotNull Path resolve(@NotNull Path folder, @NotNull String relativePath) {
        Path relative;

        try {
            relative = Path.of(relativePath);
        } catch (InvalidPathException exception) {
            throw Exceptions.newIllegalArgumentException(exception, "Invalid path in {0}: {1}", folder, relativePath);
        }

        if (relative.isAbsolute() || relative.getRoot() != null) {
            throw Exceptions.newIllegalArgumentException("A path in {0} must be relative: {1}", folder, relativePath);
        }

        Path resolved = folder.resolve(relative).normalize();

        if (!resolved.startsWith(folder)) {
            throw Exceptions.newIllegalArgumentException("The path leaves {0}: {1}", folder, relativePath);
        }

        return resolved;
    }


    private FolderPathUtils() {
    }
}
