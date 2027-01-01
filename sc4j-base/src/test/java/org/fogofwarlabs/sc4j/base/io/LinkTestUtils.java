package org.fogofwarlabs.sc4j.base.io;

import org.fogofwarlabs.sc4j.base.system.OperatingSystemUtils;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assumptions;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;

/**
 * Creates the links of tests. A test whose link the machine cannot create is aborted.
 */
public final class LinkTestUtils {
    /**
     * Creates a link to a folder: a junction on Windows, which needs no rights, a symbolic link elsewhere.
     *
     * @param link   the link to create
     * @param target the folder it leads to, which exists
     * @return the link
     * @throws IOException if the junction cannot be created
     */
    public static @NotNull Path createFolderLink(@NotNull Path link, @NotNull Path target) throws IOException {
        if (!OperatingSystemUtils.isCurrentSystemWindows()) {
            return createSymbolicLink(link, target);
        }

        Process process = new ProcessBuilder("cmd", "/c", "mklink", "/J", link.toString(), target.toString())
                .redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .start();

        try {
            process.waitFor();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }

        Assumptions.assumeTrue(Files.exists(link, LinkOption.NOFOLLOW_LINKS), "The file system cannot create junctions.");

        return link;
    }

    /**
     * Creates a symbolic link.
     *
     * @param link   the link to create
     * @param target the path it holds, relative to the link's folder or absolute
     * @return the link
     */
    public static @NotNull Path createSymbolicLink(@NotNull Path link, @NotNull Path target) {
        try {
            return Files.createSymbolicLink(link, target);
        } catch (IOException | UnsupportedOperationException exception) {
            return Assumptions.abort("The file system cannot create links: " + exception);
        }
    }


    private LinkTestUtils() {
    }
}
