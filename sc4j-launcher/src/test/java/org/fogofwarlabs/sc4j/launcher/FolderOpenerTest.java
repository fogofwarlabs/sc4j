package org.fogofwarlabs.sc4j.launcher;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Tests which paths the folder opener opens.
 */
final class FolderOpenerTest {
    @Test
    void prepare_should_create_a_missing_folder_and_keep_an_existing_one(@TempDir @NotNull Path directory) {
        Path folder = directory.resolve("maps").resolve("auto");

        Assertions.assertTrue(FolderOpener.prepare(folder));
        Assertions.assertTrue(Files.isDirectory(folder));
        Assertions.assertTrue(FolderOpener.prepare(folder));
    }

    @Test
    void prepare_should_refuse_a_file_and_a_path_below_a_file(@TempDir @NotNull Path directory) throws IOException {
        Path file = Files.writeString(directory.resolve("maps"), "not a folder");

        Assertions.assertFalse(FolderOpener.prepare(file));
        Assertions.assertFalse(FolderOpener.prepare(file.resolve("auto")));
        Assertions.assertTrue(Files.isRegularFile(file));
    }
}
