package org.fogofwarlabs.sc4j.engine.map.storage;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.FileTime;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.stream.Stream;

/**
 * Tests the map folders of a mod: the read folders searched in order with a folder's files before its subfolders and any file name, and the
 * save folder that keeps a received map under a free name, reuses a file of the same contents and never leaves the folder; a received file
 * moves into the save folder by the same rules, and the partial file of a map being received is never found; only the partial files that no
 * run holds and that did not change for the stale time are deleted as stale.
 */
final class MapFoldersTest {
    private static final int MAP_SIZE = 1000;

    private static final long MAP_SEED = 5;
    private static final long OTHER_MAP_SEED = 6;

    private static final @NotNull String SAVE_FOLDER = "downloads";

    private static byte @NotNull [] createMap(long seed) {
        byte[] contents = new byte[MAP_SIZE];

        new Random(seed).nextBytes(contents);

        return contents;
    }

    private static @NotNull Path writeMap(@NotNull Path file, byte @NotNull [] contents) throws IOException {
        Files.createDirectories(file.getParent());

        return Files.write(file, contents);
    }

    private static @NotNull MapFileMatch matchContents(byte @NotNull [] contents) {
        return file -> Arrays.equals(contents, Files.readAllBytes(file));
    }

    private static @NotNull List<@NotNull String> listNames(@NotNull Path folder) throws IOException {
        try (Stream<Path> files = Files.list(folder)) {
            return files.map(path -> path.getFileName().toString()).sorted().toList();
        }
    }


    @Test
    void find_file_should_search_the_read_folders_in_order(@TempDir @NotNull Path folder) throws IOException {
        byte[] contents = createMap(MAP_SEED);
        Path firstMaps = folder.resolve("first");
        Path secondMaps = folder.resolve("second");
        MapFolders folders = MapFolders.of(List.of(firstMaps, secondMaps), SAVE_FOLDER);
        Path secondCopy = writeMap(secondMaps.resolve("duel.map"), contents);

        Assertions.assertEquals(secondCopy, folders.findFile(matchContents(contents)), "a missing first folder is skipped");

        Path firstCopy = writeMap(firstMaps.resolve(SAVE_FOLDER).resolve("duel.map"), contents);

        Assertions.assertEquals(firstCopy, folders.findFile(matchContents(contents)), "the first folder holding a copy wins");
    }

    @Test
    void find_file_should_take_any_file_name_whose_contents_match(@TempDir @NotNull Path folder) throws IOException {
        byte[] contents = createMap(MAP_SEED);
        MapFolders folders = MapFolders.of(List.of(folder), SAVE_FOLDER);

        writeMap(folder.resolve("a same size.map"), createMap(OTHER_MAP_SEED));

        Path renamed = writeMap(folder.resolve("renamed.other"), contents);

        Assertions.assertEquals(renamed, folders.findFile(matchContents(contents)));
        Assertions.assertNull(folders.findFile(matchContents(new byte[MAP_SIZE])));
    }

    @Test
    void find_file_should_take_the_files_of_a_folder_before_its_subfolders(@TempDir @NotNull Path folder) throws IOException {
        byte[] contents = createMap(MAP_SEED);
        MapFolders folders = MapFolders.of(List.of(folder), SAVE_FOLDER);

        writeMap(folder.resolve("a").resolve("b").resolve("deepest.map"), contents);

        Path middle = writeMap(folder.resolve("a").resolve("z middle.map"), contents);
        Path top = writeMap(folder.resolve("z top.map"), contents);

        Assertions.assertEquals(top, folders.findFile(matchContents(contents)));

        Files.delete(top);

        Assertions.assertEquals(middle, folders.findFile(matchContents(contents)));
    }

    @Test
    void of_should_save_into_the_subfolder_of_the_first_read_folder() {
        MapFolders folders = MapFolders.of(List.of(Path.of("first"), Path.of("second")), SAVE_FOLDER);

        Assertions.assertEquals(List.of(Path.of("first"), Path.of("second")), folders.getReadFolders());
        Assertions.assertEquals(Path.of("first", SAVE_FOLDER), folders.getSaveFolder());
        Assertions.assertNull(MapFolders.of(List.of(), SAVE_FOLDER).getSaveFolder());
    }

    @Test
    void save_file_should_take_a_free_name_instead_of_replacing_another_file(@TempDir @NotNull Path folder) throws IOException {
        byte[] contents = createMap(MAP_SEED);
        byte[] other = createMap(OTHER_MAP_SEED);
        Path save = Files.createDirectories(folder.resolve(SAVE_FOLDER));
        Path existing = Files.write(save.resolve("held.map"), other);
        Path twin = Files.write(save.resolve("twin.map"), contents);
        MapFolders folders = new MapFolders(List.of(), save);

        Path saved = folders.saveFile("held.map", contents);

        Assertions.assertArrayEquals(other, Files.readAllBytes(existing), "the existing file keeps its bytes");
        Assertions.assertEquals(save.resolve("held (2).map"), saved);
        Assertions.assertArrayEquals(contents, Files.readAllBytes(saved));

        long modified = Files.getLastModifiedTime(twin).toMillis();

        Assertions.assertEquals(twin, folders.saveFile("twin.map", contents));
        Assertions.assertEquals(modified, Files.getLastModifiedTime(twin).toMillis(), "the same file is not written again");
        Assertions.assertEquals(save.resolve("held (2).map"), folders.saveFile("held.map", contents), "the free name with the contents is reused");

        Files.write(save.resolve("plain"), other);

        Assertions.assertEquals(save.resolve("plain (2)"), folders.saveFile("plain", contents), "a name without extension");
        Assertions.assertEquals(List.of("held (2).map", "held.map", "plain", "plain (2)", "twin.map"), listNames(save), "no partial file stays");
    }

    @Test
    void save_file_should_create_the_save_folder_and_refuse_a_name_outside_it(@TempDir @NotNull Path folder) throws IOException {
        byte[] contents = createMap(MAP_SEED);
        Path save = folder.resolve("maps").resolve(SAVE_FOLDER);
        MapFolders folders = new MapFolders(List.of(folder.resolve("maps")), save);

        for (String name : new String[]{"..", "../x.map", "a/b.map", "/abs.map", ""}) {
            Assertions.assertThrows(IOException.class, () -> folders.saveFile(name, contents), name);
        }

        Assertions.assertFalse(Files.exists(folder.resolve("x.map")));
        Assertions.assertEquals(save.toAbsolutePath().normalize().resolve("duel.map"), folders.saveFile("duel.map", contents));
        Assertions.assertThrows(IOException.class, () -> new MapFolders(List.of(folder), null).saveFile("duel.map", contents), "no save folder");
    }

    @Test
    void move_file_should_save_a_received_partial_file_that_find_file_skips(@TempDir @NotNull Path folder) throws IOException {
        byte[] contents = createMap(MAP_SEED);
        MapFolders folders = MapFolders.of(List.of(folder), SAVE_FOLDER);
        Path save = folder.resolve(SAVE_FOLDER).toAbsolutePath().normalize();
        Path partial = Files.write(folders.getPartialFile("duel"), contents);

        Assertions.assertEquals(save.resolve("map-duel.part"), partial);
        Assertions.assertNull(folders.findFile(matchContents(contents)), "a partial file is never found");

        Path saved = folders.moveFile("duel.map", partial);

        Assertions.assertEquals(save.resolve("duel.map"), saved);
        Assertions.assertEquals(saved, folders.findFile(matchContents(contents)));

        Path again = Files.write(folders.getPartialFile("again"), contents);

        Assertions.assertEquals(saved, folders.moveFile("duel.map", again), "a file of the same contents is taken");
        Assertions.assertEquals(List.of("duel.map"), listNames(save), "the received file of the same contents is deleted");
        Assertions.assertThrows(IOException.class, () -> folders.getPartialFile("../escape"));
    }

    @Test
    void delete_stale_partial_files_should_delete_old_partial_files_that_no_run_holds(@TempDir @NotNull Path folder) throws IOException {
        byte[] contents = createMap(MAP_SEED);
        MapFolders folders = MapFolders.of(List.of(folder), SAVE_FOLDER);

        long nowMillis = System.currentTimeMillis();

        Assertions.assertEquals(0, folders.deleteStalePartialFiles(nowMillis), "a missing save folder holds none");

        FileTime old = FileTime.fromMillis(nowMillis - 2L * MapFolders.STALE_PARTIAL_FILE_MILLIS);
        Path stale = Files.write(folders.getPartialFile("stale"), contents);
        Path held = Files.write(folders.getPartialFile("held"), contents);
        Path saved = folders.saveFile("duel.map", contents);

        Files.write(folders.getPartialFile("fresh"), contents);

        for (Path file : List.of(stale, held, saved)) {
            Files.setLastModifiedTime(file, old);
        }

        try (FileChannel channel = FileChannel.open(held, StandardOpenOption.WRITE)) {
            channel.lock();

            Assertions.assertEquals(1, folders.deleteStalePartialFiles(nowMillis));
        }

        Assertions.assertEquals(List.of("duel.map", "map-fresh.part", "map-held.part"), listNames(saved.getParent()),
                                "a fresh, a held and a complete file stay");
    }
}
