package org.fogofwarlabs.sc4j.launcher.testmod;

import org.jetbrains.annotations.NotNull;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * The code of a test mod that uses a part of the JDK that is closed to mods: the file classes.
 */
public final class ClosedMod {
    /**
     * Tests whether a file exists.
     *
     * @param file the file
     * @return {@code true} if it exists, {@code false} otherwise
     */
    public static boolean exists(@NotNull String file) {
        return Files.exists(Path.of(file));
    }


    private ClosedMod() {
    }
}
