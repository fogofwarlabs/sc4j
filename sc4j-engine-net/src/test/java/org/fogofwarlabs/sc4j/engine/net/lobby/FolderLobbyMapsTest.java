package org.fogofwarlabs.sc4j.engine.net.lobby;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.engine.game.MapReference;
import org.fogofwarlabs.sc4j.engine.map.storage.MapFolders;
import org.fogofwarlabs.sc4j.net.transfer.TransferSource;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.*;
import java.util.stream.Stream;

/**
 * Tests that the folder lobby maps find maps by the size and digest of their contents and receive maps into resumable partial files of the
 * save folder.
 */
final class FolderLobbyMapsTest {
    private static final int MAP_SIZE = 1000;
    private static final int HELD_BYTES = 400;

    private static final long MAP_SEED = 5;
    private static final long OTHER_MAP_SEED = 6;
    /**
     * The time a changed file's modification time is moved forward by, in milliseconds.
     */
    private static final long CHANGE_MILLIS = 2000L;

    private static final @NotNull String SAVE_FOLDER = "downloads";
    private static final @NotNull String EXTENSION = ".map";

    private static byte @NotNull [] createMap(long seed) {
        byte[] contents = new byte[MAP_SIZE];

        new Random(seed).nextBytes(contents);

        return contents;
    }

    private static @NotNull MapFolders createFolders(@NotNull Path folder) {
        return MapFolders.of(List.of(LocalFolder.of(folder)), SAVE_FOLDER);
    }

    private static @NotNull LocalFile findPartialFile(@NotNull MapFolders folders, @NotNull MapReference map) throws IOException {
        return folders.getPartialFile(HexFormat.of().formatHex(map.getDigest()));
    }

    private static void receive(@NotNull FolderLobbyMaps maps, @NotNull MapReference map, byte @NotNull [] contents) throws IOException {
        try (MapReceiver receiver = maps.createReceiver(map)) {
            receiver.write(ByteBuffer.wrap(contents));
            receiver.keep();
        }
    }

    private static @NotNull List<@NotNull String> listNames(@NotNull Path folder) throws IOException {
        try (Stream<Path> files = Files.list(folder)) {
            return files.map(path -> path.getFileName().toString()).sorted().toList();
        }
    }


    @Test
    void has_map_should_find_the_contents_under_any_file_name(@TempDir @NotNull Path folder) throws IOException {
        byte[] contents = createMap(MAP_SEED);
        FolderLobbyMaps maps = new FolderLobbyMaps(createFolders(folder), EXTENSION);
        MapReference duel = MapReference.create("Duel", contents);

        Assertions.assertFalse(maps.hasMap(duel));

        Files.write(folder.resolve("other.map"), createMap(OTHER_MAP_SEED));
        Files.write(Files.createDirectories(folder.resolve("old")).resolve("renamed copy.bin"), contents);

        Assertions.assertTrue(maps.hasMap(duel));
        Assertions.assertArrayEquals(contents, maps.readMap(duel));
        Assertions.assertNull(maps.readMap(MapReference.create("Duel", new byte[MAP_SIZE])));
        Assertions.assertNull(maps.openMap(MapReference.create("Duel", new byte[MAP_SIZE])));

        try (TransferSource source = maps.openMap(duel)) {
            ByteBuffer read = ByteBuffer.allocate(MAP_SIZE);

            Objects.requireNonNull(source).read(0L, read);

            Assertions.assertArrayEquals(contents, read.array(), "the host sends the file's contents");
        }
    }

    @Test
    void find_file_should_take_only_a_file_of_the_reference_size(@TempDir @NotNull Path folder) throws IOException {
        byte[] contents = createMap(MAP_SEED);
        FolderLobbyMaps maps = new FolderLobbyMaps(createFolders(folder), EXTENSION);
        MapReference duel = MapReference.create("Duel", contents);
        Path file = Files.write(folder.resolve("duel.map"), contents);

        Assertions.assertEquals(LocalFile.of(file), maps.findFile(duel));
        Assertions.assertNull(maps.findFile(new MapReference("Duel", MAP_SIZE + 1L, duel.getDigest())), "a file of another size is passed over");
    }

    @Test
    void has_map_should_see_a_file_that_changed_since_the_last_check(@TempDir @NotNull Path folder) throws IOException {
        byte[] contents = createMap(MAP_SEED);
        byte[] other = createMap(OTHER_MAP_SEED);
        FolderLobbyMaps maps = new FolderLobbyMaps(createFolders(folder), EXTENSION);
        Path file = Files.write(folder.resolve("duel.map"), contents);

        Assertions.assertTrue(maps.hasMap(MapReference.create("Duel", contents)));

        FileTime checked = Files.getLastModifiedTime(file);

        Files.write(file, other);
        Files.setLastModifiedTime(file, FileTime.fromMillis(checked.toMillis() + CHANGE_MILLIS));

        Assertions.assertFalse(maps.hasMap(MapReference.create("Duel", contents)), "the old contents are gone");
        Assertions.assertTrue(maps.hasMap(MapReference.create("Duel", other)));
    }

    @Test
    void create_receiver_should_save_a_complete_map_under_its_name_in_the_save_folder(@TempDir @NotNull Path folder) throws IOException {
        byte[] contents = createMap(MAP_SEED);
        FolderLobbyMaps maps = new FolderLobbyMaps(createFolders(folder), EXTENSION);
        MapReference duel = MapReference.create("Duel: Two/Three", contents);

        receive(maps, duel, contents);

        Path saved = folder.resolve(SAVE_FOLDER).resolve("Duel_ Two_Three.map");

        Assertions.assertArrayEquals(contents, Files.readAllBytes(saved));
        Assertions.assertTrue(maps.hasMap(duel));
        Assertions.assertTrue(maps.hasMap(MapReference.create("Another name", contents)), "the digest names the contents");

        receive(maps, duel, contents);

        Assertions.assertEquals(List.of(saved.getFileName().toString()), listNames(saved.getParent()), "the same map is saved once");
    }

    @Test
    void create_receiver_should_resume_after_the_bytes_of_a_partial_file_left_behind(@TempDir @NotNull Path folder) throws IOException {
        byte[] contents = createMap(MAP_SEED);
        MapFolders folders = createFolders(folder);
        FolderLobbyMaps maps = new FolderLobbyMaps(folders, EXTENSION, MAP_SIZE, MapFileCheck.NONE);
        MapReference duel = MapReference.create("Duel", contents);

        findPartialFile(folders, duel).write(Arrays.copyOf(contents, HELD_BYTES));

        try (FileMapReceiver resumed = maps.createReceiver(duel)) {
            Assertions.assertEquals(HELD_BYTES, resumed.getLength());
            Assertions.assertEquals(MAP_SIZE, resumed.getMaximumLength());
            Assertions.assertThrows(IOException.class, () -> resumed.write(ByteBuffer.wrap(contents)), "the receiver takes at most the map length");
            Assertions.assertFalse(maps.hasMap(duel), "a partial file is no map");

            resumed.write(ByteBuffer.wrap(contents, HELD_BYTES, contents.length - HELD_BYTES));
            resumed.keep();
        }

        Assertions.assertTrue(maps.hasMap(duel));
    }

    @Test
    void close_should_leave_the_partial_file_of_a_map_that_was_not_kept_to_resume_after(@TempDir @NotNull Path folder) throws IOException {
        byte[] contents = createMap(MAP_SEED);
        MapFolders folders = createFolders(folder);
        FolderLobbyMaps maps = new FolderLobbyMaps(folders, EXTENSION, MAP_SIZE, MapFileCheck.NONE);
        MapReference duel = MapReference.create("Duel", contents);
        LocalFile partial = findPartialFile(folders, duel);

        try (FileMapReceiver first = maps.createReceiver(duel);
             FileMapReceiver second = maps.createReceiver(duel)) {
            first.write(ByteBuffer.wrap(contents, 0, HELD_BYTES));

            Assertions.assertEquals(partial, first.getFile());
            Assertions.assertNotEquals(first.getFile(), second.getFile(), "a receiver of another run takes another partial file");
            Assertions.assertEquals(0L, second.getLength());
            Assertions.assertTrue(first.getFile().exists() && second.getFile().exists());
        }

        Assertions.assertEquals(List.of(partial.getName()), listNames(folder.resolve(SAVE_FOLDER)), "the empty file is deleted");

        try (FileMapReceiver again = maps.createReceiver(duel)) {
            Assertions.assertEquals(HELD_BYTES, again.getLength(), "a later download resumes after the received bytes");

            again.write(ByteBuffer.wrap(contents, HELD_BYTES, contents.length - HELD_BYTES));
            again.keep();
        }

        Assertions.assertTrue(maps.hasMap(duel));
    }

    @Test
    void close_should_delete_the_partial_file_of_a_map_whose_bytes_are_bad(@TempDir @NotNull Path folder) throws IOException {
        byte[] contents = createMap(MAP_SEED);
        FolderLobbyMaps maps = new FolderLobbyMaps(createFolders(folder), EXTENSION, MAP_SIZE, MapFileCheck.NONE);
        MapReference duel = MapReference.create("Duel", contents);

        try (FileMapReceiver emptied = maps.createReceiver(duel)) {
            emptied.write(ByteBuffer.wrap(contents, 0, HELD_BYTES));
            emptied.truncate();
        }

        Assertions.assertEquals(List.of(), listNames(folder.resolve(SAVE_FOLDER)), "an emptied partial file is deleted");

        try (FileMapReceiver overrun = maps.createReceiver(duel)) {
            overrun.write(ByteBuffer.wrap(contents, 0, HELD_BYTES));

            Assertions.assertThrows(IOException.class, () -> overrun.write(ByteBuffer.wrap(contents)), "the receiver takes at most the map length");
        }

        Assertions.assertEquals(List.of(), listNames(folder.resolve(SAVE_FOLDER)), "a partial file whose writing failed is deleted");
    }

    @Test
    void create_receiver_should_delete_the_stale_partial_files_first(@TempDir @NotNull Path folder) throws IOException {
        byte[] contents = createMap(MAP_SEED);
        MapFolders folders = createFolders(folder);
        FolderLobbyMaps maps = new FolderLobbyMaps(folders, EXTENSION);
        MapReference other = MapReference.create("Other", createMap(OTHER_MAP_SEED));
        LocalFile stale = findPartialFile(folders, other);
        long staleMillis = System.currentTimeMillis() - 2L * MapFolders.STALE_PARTIAL_FILE_MILLIS;

        stale.write(contents);
        Files.setLastModifiedTime(stale.resolvePath(true), FileTime.fromMillis(staleMillis));

        try (FileMapReceiver receiver = maps.createReceiver(MapReference.create("Duel", contents))) {
            Assertions.assertFalse(stale.exists(), "the stale partial file is deleted");
            Assertions.assertEquals(List.of(receiver.getFile().getName()), listNames(folder.resolve(SAVE_FOLDER)));
        }
    }

    @Test
    void create_receiver_should_drop_a_map_that_fails_the_check(@TempDir @NotNull Path folder) throws IOException {
        byte[] contents = createMap(MAP_SEED);
        MapFileCheck refusing = (map, file) -> {
            throw Exceptions.newIOException("The file {0} is no map.", file);
        };
        FolderLobbyMaps maps = new FolderLobbyMaps(createFolders(folder), EXTENSION, MAP_SIZE, refusing);
        MapReference duel = MapReference.create("Duel", contents);

        Assertions.assertThrows(IOException.class, () -> receive(maps, duel, contents));
        Assertions.assertEquals(List.of(), listNames(folder.resolve(SAVE_FOLDER)), "neither the map nor its partial file stays");
        Assertions.assertFalse(maps.hasMap(duel));
    }

    @Test
    void create_receiver_should_fail_without_a_save_folder() {
        byte[] contents = createMap(MAP_SEED);
        FolderLobbyMaps maps = new FolderLobbyMaps(MapFolders.of(List.of(), SAVE_FOLDER), EXTENSION);

        Assertions.assertThrows(IOException.class, () -> maps.createReceiver(MapReference.create("Duel", contents)));
    }
}
