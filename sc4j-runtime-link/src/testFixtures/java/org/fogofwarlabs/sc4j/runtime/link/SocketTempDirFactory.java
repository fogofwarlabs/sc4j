package org.fogofwarlabs.sc4j.runtime.link;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.extension.AnnotatedElementContext;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.io.TempDirFactory;

import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Creates short temporary folders for tests that bind launcher link sockets, for socket paths within
 * {@link LauncherLinkAddress#MAXIMUM_SOCKET_PATH_LENGTH}: under {@code /tmp} where it exists, else under the JVM's temporary folder, named by
 * the first free number.
 */
public final class SocketTempDirFactory implements TempDirFactory {
    private static final @NotNull Path UNIX_TEMPORARY_FOLDER = Path.of("/tmp");
    private static final @NotNull String PREFIX = "link-";

    /**
     * Creates the temporary folder of a test.
     *
     * @param elementContext   the annotated field or parameter
     * @param extensionContext the context of the test
     * @return the created folder
     * @throws IOException if the folder cannot be created
     */
    @Override
    public @NotNull Path createTempDirectory(@NotNull AnnotatedElementContext elementContext, @NotNull ExtensionContext extensionContext) throws IOException {
        Path parent = Files.isDirectory(UNIX_TEMPORARY_FOLDER) && UNIX_TEMPORARY_FOLDER.isAbsolute() ? UNIX_TEMPORARY_FOLDER
                                                                                                     : Path.of(System.getProperty("java.io.tmpdir"));

        for (int index = 0; ; index++) {
            try {
                return Files.createDirectory(parent.resolve(PREFIX + index));
            } catch (FileAlreadyExistsException ignored) {
                // The number is taken; the next one is tried.
            }
        }
    }
}
