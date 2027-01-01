package org.fogofwarlabs.sc4j.engine.map.storage;

import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.base.permission.PermissionStore;
import org.fogofwarlabs.sc4j.base.system.OperatingSystemUtils;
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
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;

/**
 * Tests the search, save, move and stale partial file rules of {@link MapFolders}.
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
        return file -> Arrays.equals(contents, file.readAllBytes());
    }

    /**
     * Links a folder: with a junction on Windows, which needs no privilege, else with a symbolic link.
     */
    private static void createFolderLink(@NotNull Path link, @NotNull Path target) throws IOException, InterruptedException {
        if (OperatingSystemUtils.isCurrentSystemWindows()) {
            new ProcessBuilder("cmd", "/c", "mklink", "/J", link.toString(), target.toString()).redirectOutput(ProcessBuilder.Redirect.DISCARD)
                                                                                               .start()
                                                                                               .waitFor();
        } else {
            Files.createSymbolicLink(link, target);
        }

        Assertions.assertTrue(Files.exists(link), "the link is created");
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
        MapFolders folders = MapFolders.of(List.of(LocalFolder.of(firstMaps), LocalFolder.of(secondMaps)), SAVE_FOLDER);
        Path secondCopy = writeMap(secondMaps.resolve("duel.map"), contents);

        Assertions.assertEquals(LocalFile.of(secondCopy), folders.findFile(matchContents(contents)), "a missing first folder is skipped");

        Path firstCopy = writeMap(firstMaps.resolve(SAVE_FOLDER).resolve("duel.map"), contents);

        Assertions.assertEquals(LocalFile.of(firstCopy), folders.findFile(matchContents(contents)), "the first folder holding a copy wins");
    }

    @Test
    void find_file_should_take_any_file_name_whose_contents_match(@TempDir @NotNull Path folder) throws IOException {
        byte[] contents = createMap(MAP_SEED);
        MapFolders folders = MapFolders.of(List.of(LocalFolder.of(folder)), SAVE_FOLDER);

        writeMap(folder.resolve("a same size.map"), createMap(OTHER_MAP_SEED));

        Path renamed = writeMap(folder.resolve("renamed.other"), contents);

        Assertions.assertEquals(LocalFile.of(renamed), folders.findFile(matchContents(contents)));
        Assertions.assertNull(folders.findFile(matchContents(new byte[MAP_SIZE])));
    }

    @Test
    void find_file_should_take_the_files_of_a_folder_before_its_subfolders(@TempDir @NotNull Path folder) throws IOException {
        byte[] contents = createMap(MAP_SEED);
        MapFolders folders = MapFolders.of(List.of(LocalFolder.of(folder)), SAVE_FOLDER);

        writeMap(folder.resolve("a").resolve("b").resolve("deepest.map"), contents);

        Path middle = writeMap(folder.resolve("a").resolve("z middle.map"), contents);
        Path top = writeMap(folder.resolve("z top.map"), contents);

        Assertions.assertEquals(LocalFile.of(top), folders.findFile(matchContents(contents)));

        Files.delete(top);

        Assertions.assertEquals(LocalFile.of(middle), folders.findFile(matchContents(contents)));
    }

    @Test
    void find_file_should_not_enter_a_linked_folder(@TempDir @NotNull Path folder) throws IOException, InterruptedException {
        byte[] contents = createMap(MAP_SEED);
        Path maps = Files.createDirectories(folder.resolve("mod").resolve("maps"));
        Path outside = folder.resolve("outside");
        List<String> asked = new ArrayList<>();
        PermissionStore store = new PermissionStore(folder.resolve("mod"), permissions -> {
            permissions.forEach(permission -> asked.add(permission.toString()));

            return CompletableFuture.completedFuture(permissions);
        }, Runnable::run);

        writeMap(outside.resolve("linked.map"), contents);
        createFolderLink(maps.resolve("link"), outside);

        MapFolders ownFolders = MapFolders.of(List.of(LocalFolder.of(maps)), SAVE_FOLDER);
        MapFolders runFolders = MapFolders.of(List.of(LocalFolder.of(maps, store)), SAVE_FOLDER);

        Assertions.assertNull(ownFolders.findFile(matchContents(contents)));
        Assertions.assertNull(runFolders.findFile(matchContents(contents)));
        Assertions.assertEquals(List.of(), asked, "a link asks nothing");

        Path copy = writeMap(maps.resolve("copy").resolve("duel.map"), contents);

        Assertions.assertEquals(LocalFile.of(copy), runFolders.findFile(matchContents(contents)), "the search goes on after the link");
    }

    @Test
    void of_should_save_into_the_subfolder_of_the_first_read_folder(@TempDir @NotNull Path folder) {
        LocalFolder first = LocalFolder.of(folder.resolve("first"));
        LocalFolder second = LocalFolder.of(folder.resolve("second"));
        MapFolders folders = MapFolders.of(List.of(first, second), SAVE_FOLDER);

        Assertions.assertEquals(List.of(first, second), folders.getReadFolders());
        Assertions.assertEquals(first.getFolder(SAVE_FOLDER), folders.findSaveFolder());
        Assertions.assertNull(MapFolders.of(List.of(), SAVE_FOLDER).findSaveFolder());
    }

    @Test
    void save_file_should_take_a_free_name_instead_of_replacing_another_file(@TempDir @NotNull Path folder) throws IOException {
        byte[] contents = createMap(MAP_SEED);
        byte[] other = createMap(OTHER_MAP_SEED);
        Path save = Files.createDirectories(folder.resolve(SAVE_FOLDER));
        Path existing = Files.write(save.resolve("held.map"), other);
        Path twin = Files.write(save.resolve("twin.map"), contents);
        MapFolders folders = new MapFolders(List.of(), LocalFolder.of(save));

        LocalFile saved = folders.saveFile("held.map", contents);

        Assertions.assertArrayEquals(other, Files.readAllBytes(existing), "the existing file keeps its bytes");
        Assertions.assertEquals(LocalFile.of(save.resolve("held (2).map")), saved);
        Assertions.assertArrayEquals(contents, saved.readAllBytes());

        long modified = Files.getLastModifiedTime(twin).toMillis();

        Assertions.assertEquals(LocalFile.of(twin), folders.saveFile("twin.map", contents));
        Assertions.assertEquals(modified, Files.getLastModifiedTime(twin).toMillis(), "the same file is not written again");
        Assertions.assertEquals(saved, folders.saveFile("held.map", contents), "the free name with the contents is reused");

        Files.write(save.resolve("plain"), other);

        Assertions.assertEquals(LocalFile.of(save.resolve("plain (2)")), folders.saveFile("plain", contents), "a name without extension");
        Assertions.assertEquals(List.of("held (2).map", "held.map", "plain", "plain (2)", "twin.map"), listNames(save), "no partial file stays");
    }

    @Test
    void save_file_should_create_the_save_folder_and_refuse_a_name_outside_it(@TempDir @NotNull Path folder) throws IOException {
        byte[] contents = createMap(MAP_SEED);
        Path save = folder.resolve("maps").resolve(SAVE_FOLDER);
        MapFolders folders = new MapFolders(List.of(LocalFolder.of(folder.resolve("maps"))), LocalFolder.of(save));

        for (String name : List.of("..", "../x.map", "a/b.map", "a/../b.map", save.resolve("abs.map").toString(), "/abs.map", "")) {
            Assertions.assertThrows(IOException.class, () -> folders.saveFile(name, contents), name);
        }

        Assertions.assertEquals(List.of(), listNames(folder), "a refused name creates nothing");
        Assertions.assertEquals(LocalFile.of(save.resolve("duel.map")), folders.saveFile("duel.map", contents));
        Assertions.assertThrows(IOException.class, () -> new MapFolders(List.of(LocalFolder.of(folder)), null).saveFile("duel.map", contents),
                                "no save folder");
    }

    @Test
    void move_file_should_save_a_received_partial_file_that_find_file_skips(@TempDir @NotNull Path folder) throws IOException {
        byte[] contents = createMap(MAP_SEED);
        MapFolders folders = MapFolders.of(List.of(LocalFolder.of(folder)), SAVE_FOLDER);
        Path save = folder.resolve(SAVE_FOLDER);
        LocalFile partial = folders.getPartialFile("duel");

        partial.write(contents);

        Assertions.assertEquals(LocalFile.of(save.resolve("map-duel.part")), partial);
        Assertions.assertNull(folders.findFile(matchContents(contents)), "a partial file is never found");

        LocalFile saved = folders.moveFile("duel.map", partial);

        Assertions.assertEquals(LocalFile.of(save.resolve("duel.map")), saved);
        Assertions.assertEquals(saved, folders.findFile(matchContents(contents)));

        LocalFile again = folders.getPartialFile("again");

        again.write(contents);

        Assertions.assertEquals(saved, folders.moveFile("duel.map", again), "a file of the same contents is taken");
        Assertions.assertEquals(List.of("duel.map"), listNames(save), "the received file of the same contents is deleted");
        Assertions.assertThrows(IOException.class, () -> folders.getPartialFile("../escape"));
    }

    @Test
    void delete_stale_partial_files_should_delete_old_partial_files_that_no_run_holds(@TempDir @NotNull Path folder) throws IOException {
        byte[] contents = createMap(MAP_SEED);
        MapFolders folders = MapFolders.of(List.of(LocalFolder.of(folder)), SAVE_FOLDER);

        long nowMillis = System.currentTimeMillis();

        Assertions.assertEquals(0, folders.deleteStalePartialFiles(nowMillis), "a missing save folder holds none");

        FileTime old = FileTime.fromMillis(nowMillis - 2L * MapFolders.STALE_PARTIAL_FILE_MILLIS);
        LocalFile held = folders.getPartialFile("held");

        folders.getPartialFile("stale").write(contents);
        folders.getPartialFile("fresh").write(contents);
        folders.saveFile("duel.map", contents);
        held.write(contents);

        for (String name : List.of("map-stale.part", "map-held.part", "duel.map")) {
            Files.setLastModifiedTime(folder.resolve(SAVE_FOLDER).resolve(name), old);
        }

        try (FileChannel channel = FileChannel.open(held.resolvePath(true), StandardOpenOption.WRITE)) {
            channel.lock();

            Assertions.assertEquals(1, folders.deleteStalePartialFiles(nowMillis));
        }

        Assertions.assertEquals(List.of("duel.map", "map-fresh.part", "map-held.part"), listNames(folder.resolve(SAVE_FOLDER)),
                                "a fresh, a held and a complete file stay");
    }
}
