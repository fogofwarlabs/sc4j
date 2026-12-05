package org.fogofwarlabs.sc4j.install;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;

/**
 * Finds the development install of the source tree, {@code <repository>/build/dev-install}, which the build assembles, from a class folder
 * of a module ({@code <repository>/<module>/build/classes/java/main}): a program run from its class folders uses it as its install.
 */
public final class DevelopmentInstall {
    /**
     * The development install below the repository root.
     */
    public static final @NotNull String FOLDER = "build/dev-install";

    /**
     * The number of folders from a module's class folder ({@code <module>/build/classes/java/main}) up to the repository root.
     */
    private static final int CLASS_FOLDER_DEPTH = 5;
    private static final @NotNull Path CLASS_FOLDER_SUFFIX = Path.of("build", "classes", "java", "main");

    /**
     * Finds the development install of a class folder.
     *
     * @param classFolder the absolute, normalized location of a program's classes
     * @return {@code <repository>/build/dev-install}, or {@code null} if the location is no class folder of a module of the source tree
     */
    public static @Nullable Path find(@NotNull Path classFolder) {
        if (!classFolder.endsWith(CLASS_FOLDER_SUFFIX) || classFolder.getNameCount() <= CLASS_FOLDER_DEPTH) {
            return null;
        }

        Path repository = classFolder;

        for (int level = 0; level < CLASS_FOLDER_DEPTH; level++) {
            repository = repository.getParent();
        }

        return repository.resolve(FOLDER);
    }


    private DevelopmentInstall() {
    }
}
