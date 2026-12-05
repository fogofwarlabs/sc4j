package org.fogofwarlabs.sc4j.engine.app;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.file.GameFileFormat;
import org.fogofwarlabs.sc4j.engine.file.GameFileSummary;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Tests that the list of a folder's game files leaves out a file that cannot be read and keeps the others.
 */
final class GameFileListUtilsTest {
    private static final @NotNull String MAGIC = "TESTREP ";

    /**
     * Reads test replays: the magic, then the map name. Checking a file deletes another file of the folder, as a file removed while the
     * folder is listed.
     */
    private static final class DeletingFormat implements GameFileFormat<GameFileSummary> {
        private final @NotNull Path deleted;

        private DeletingFormat(@NotNull Path deleted) {
            this.deleted = deleted;
        }

        @Override
        public @NotNull String getName() {
            return "test replay";
        }

        @Override
        public @NotNull String getFileExtension() {
            return "sc4r";
        }

        @Override
        public boolean matches(byte @NotNull [] contents) {
            try {
                Files.deleteIfExists(this.deleted);
            } catch (IOException exception) {
                throw Exceptions.newUncheckedIOException(exception);
            }

            return new String(contents, StandardCharsets.UTF_8).startsWith(MAGIC);
        }

        @Override
        public @NotNull GameFileSummary readSummary(byte @NotNull [] contents) {
            return new GameFileSummary(new String(contents, StandardCharsets.UTF_8).substring(MAGIC.length()), contents.length, 2);
        }
    }

    @Test
    void list_should_leave_out_a_file_that_cannot_be_read(@TempDir @NotNull Path folder) throws IOException {
        Path removed = folder.resolve("b-removed.sc4r");

        Files.writeString(folder.resolve("a-first.sc4r"), MAGIC + "Hollow", StandardCharsets.UTF_8);
        Files.writeString(removed, MAGIC + "Ford", StandardCharsets.UTF_8);
        Files.writeString(folder.resolve("c-third.sc4r"), MAGIC + "Ridge", StandardCharsets.UTF_8);

        List<GameFileEntry> entries = GameFileListUtils.list(folder, List.of(new DeletingFormat(removed)));

        Assertions.assertEquals(List.of("Hollow", "Ridge"), entries.stream().map(entry -> entry.getSummary().getMapName()).sorted().toList());
    }
}
