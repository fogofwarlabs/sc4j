package org.fogofwarlabs.sc4j.engine.app;

import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.engine.file.GameFileFormat;
import org.fogofwarlabs.sc4j.engine.file.GameFileSummary;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/**
 * Lists the stored games of a folder through a mod's registered formats of one kind: the replays its replay formats read, or the saved games its
 * save formats read. A file that no format recognizes is left out; a file that cannot be read or whose header cannot be read is left out and
 * logged; a file of another version or content of the mod is listed when its format summarizes it ({@link GameFileSummary#findMismatch()}); a
 * missing folder lists nothing. The entries are sorted newest first (by the time the file was last written), files of the same time by name.
 */
public final class GameFileListUtils {
    private static final @NotNull Logger LOGGER = Logger.of(GameFileListUtils.class);

    /**
     * Orders entries newest first, entries of the same time by file name.
     */
    private static final @NotNull Comparator<GameFileEntry> NEWEST_FIRST = Comparator.comparing(GameFileEntry::getModifiedTime).reversed()
                                                                                     .thenComparing(entry -> entry.getPath().getFileName().toString());

    /**
     * Lists the game files of a folder that a mod's formats of one kind read.
     *
     * @param folder  the folder, searched without its subfolders
     * @param formats the mod's formats of the kind, in registration order
     * @return the entries, newest first
     * @throws IOException if the folder cannot be listed
     */
    public static @NotNull List<@NotNull GameFileEntry> list(@NotNull Path folder, @NotNull List<? extends @NotNull GameFileFormat<?>> formats) throws IOException {
        List<GameFileEntry> entries = new ArrayList<>();

        for (Path file : listFiles(folder)) {
            try {
                byte[] contents = Files.readAllBytes(file);
                GameFileFormat<?> format = GameFileFormat.find(formats, contents);

                if (format == null) {
                    continue;
                }

                entries.add(new GameFileEntry(file, format.getName(), Files.getLastModifiedTime(file).toInstant(), format.readSummary(contents)));
            } catch (IOException exception) {
                LOGGER.warning("GAME FILE SKIPPED: {0} ({1})", file, exception.getMessage());
            }
        }

        entries.sort(NEWEST_FIRST);

        return entries;
    }

    private static @NotNull List<@NotNull Path> listFiles(@NotNull Path folder) throws IOException {
        if (!Files.isDirectory(folder)) {
            return List.of();
        }

        try (Stream<Path> files = Files.list(folder)) {
            return files.filter(Files::isRegularFile).sorted(Comparator.comparing(file -> file.getFileName().toString())).toList();
        }
    }

    private GameFileListUtils() {
    }
}
