package org.fogofwarlabs.sc4j.base.file;

import org.fogofwarlabs.sc4j.base.io.LinkTestUtils;
import org.fogofwarlabs.sc4j.base.system.OperatingSystemUtils;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.channels.ClosedChannelException;
import java.nio.channels.FileChannel;
import java.nio.channels.NonWritableChannelException;
import java.nio.channels.SeekableByteChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.stream.Stream;

/**
 * Tests what each use of a file does on the disk. No permission is needed here.
 */
final class LocalFileTest {
    private static final @NotNull String MAP = "maps/a.scx";

    @TempDir
    private Path directory;

    private Path root;
    private LocalFolder folder;

    private static byte @NotNull [] encode(@NotNull String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    private static @NotNull List<@NotNull String> listNames(@NotNull Path folder) throws IOException {
        try (Stream<Path> entries = Files.list(folder)) {
            return entries.map(entry -> entry.getFileName().toString()).sorted().toList();
        }
    }

    @BeforeEach
    void createFiles() throws IOException {
        this.root   = this.directory.toRealPath();
        this.folder = LocalFolder.of(this.root);

        Files.createDirectories(this.root.resolve("maps"));
        Files.writeString(this.root.resolve(MAP), "map");
    }

    @Test
    void a_file_should_tell_its_name_place_size_and_time() throws IOException {
        LocalFile file = this.folder.getFile(MAP);

        Assertions.assertEquals("a.scx", file.getName());
        Assertions.assertEquals(this.root.resolve(MAP).toString(), file.getLocation());
        Assertions.assertEquals(file.getLocation(), file.toString());
        Assertions.assertEquals(this.folder.getFolder("maps"), file.findFolder());
        Assertions.assertNull(LocalFile.of(this.root.resolve(MAP)).findFolder());
        Assertions.assertEquals(3L, file.getSize());
        Assertions.assertTrue(file.getModifiedTime().isAfter(Instant.EPOCH));
        Assertions.assertTrue(file.exists());
        Assertions.assertFalse(this.folder.getFile("maps").exists());
        Assertions.assertFalse(this.folder.getFile("maps/b.scx").exists());
    }

    @Test
    void equals_should_compare_the_location() {
        LocalFile file = this.folder.getFile(MAP);

        Assertions.assertEquals(file, LocalFile.of(this.root.resolve("x/../maps/a.scx")));
        Assertions.assertEquals(file.hashCode(), LocalFile.of(this.root.resolve("x/../maps/a.scx")).hashCode());
        Assertions.assertNotEquals(file, this.folder.getFile("maps/b.scx"));
    }

    @Test
    void read_should_give_the_contents() throws IOException {
        LocalFile file = this.folder.getFile(MAP);

        Assertions.assertEquals("map", file.readText());
        Assertions.assertArrayEquals(encode("map"), file.readAllBytes());

        try (InputStream input = file.openInput()) {
            Assertions.assertArrayEquals(encode("map"), input.readAllBytes());
        }

        Assertions.assertThrows(NoSuchFileException.class, this.folder.getFile("maps/b.scx")::readAllBytes);
        Assertions.assertThrows(IOException.class, this.folder.getFile("maps")::readAllBytes);
    }

    @Test
    void write_should_create_folders_replace_and_leave_no_other_file() throws IOException {
        LocalFile file = this.folder.getFile("n/m/f.txt");

        file.writeText("abc");

        Assertions.assertEquals("abc", file.readText());

        file.write(encode("abcd"));

        Assertions.assertEquals("abcd", file.readText());
        Assertions.assertEquals(List.of("f.txt"), listNames(this.root.resolve("n/m")));
    }

    @Test
    void write_new_should_write_once() throws IOException {
        LocalFile file = this.folder.getFile("new/one.txt");

        Assertions.assertTrue(file.writeNew(encode("first")));
        Assertions.assertFalse(file.writeNew(encode("second")));
        Assertions.assertEquals("first", file.readText());
        Assertions.assertThrows(IOException.class, () -> this.folder.getFile("maps").writeNew(new byte[1]));
    }

    @Test
    void open_output_should_replace_and_open_append_should_continue() throws IOException {
        LocalFile file = this.folder.getFile("log/a.txt");

        for (String text : List.of("first", "x")) {
            try (OutputStream output = file.openOutput()) {
                output.write(encode(text));
            }
        }

        for (String text : List.of("y", "z")) {
            try (OutputStream output = file.openAppend()) {
                output.write(encode(text));
            }
        }

        Assertions.assertEquals("xyz", file.readText());
    }

    @Test
    void copy_to_should_replace_the_target_and_refuse_a_folder() throws IOException {
        LocalFile copy = this.folder.getFile("copies/b.scx");

        copy.writeText("old");
        this.folder.getFile(MAP).copyTo(copy);

        Assertions.assertEquals("map", copy.readText());
        Assertions.assertEquals("map", this.folder.getFile(MAP).readText());
        Assertions.assertEquals(List.of("b.scx"), listNames(this.root.resolve("copies")));

        Assertions.assertThrows(IOException.class, () -> this.folder.getFile("maps").copyTo(this.folder.getFile("maps2")));
        Assertions.assertFalse(Files.exists(this.root.resolve("maps2")));
    }

    @Test
    void move_to_should_replace_the_target() throws IOException {
        LocalFile target = this.folder.getFile("moved/b.scx");

        target.writeText("old");
        this.folder.getFile(MAP).moveTo(target);

        Assertions.assertEquals("map", target.readText());
        Assertions.assertFalse(this.folder.getFile(MAP).exists());
    }

    @Test
    void move_to_should_refuse_folders_on_both_sides() throws IOException {
        Files.createDirectories(this.root.resolve("empty"));

        Assertions.assertThrows(IOException.class, () -> this.folder.getFile("maps").moveTo(this.folder.getFile("maps2")));
        Assertions.assertThrows(IOException.class, () -> this.folder.getFile(MAP).moveTo(this.folder.getFile("empty")));
        Assertions.assertTrue(Files.isDirectory(this.root.resolve("empty")));
        Assertions.assertEquals("map", this.folder.getFile(MAP).readText());
    }

    @Test
    void move_to_should_refuse_a_link() {
        LinkTestUtils.createSymbolicLink(this.root.resolve("link"), Path.of("maps", "a.scx"));

        Assertions.assertThrows(IOException.class, () -> this.folder.getFile("link").moveTo(this.folder.getFile("maps/link")));
        Assertions.assertTrue(Files.isSymbolicLink(this.root.resolve("link")));
    }

    @Test
    void delete_should_tell_whether_the_file_was_there_and_refuse_a_folder() throws IOException {
        Assertions.assertTrue(this.folder.getFile(MAP).delete());
        Assertions.assertFalse(this.folder.getFile(MAP).delete());
        Assertions.assertThrows(IOException.class, this.folder.getFile("maps")::delete);
        Assertions.assertTrue(Files.isDirectory(this.root.resolve("maps")));
    }

    @Test
    void delete_should_delete_a_link_and_keep_its_target() throws IOException {
        LinkTestUtils.createSymbolicLink(this.root.resolve("link"), Path.of("maps", "a.scx"));

        Assertions.assertTrue(this.folder.getFile("link").delete());
        Assertions.assertFalse(Files.exists(this.root.resolve("link"), LinkOption.NOFOLLOW_LINKS));
        Assertions.assertEquals("map", this.folder.getFile(MAP).readText());
    }

    @Test
    void open_channel_should_read_at_any_position() throws IOException {
        SeekableByteChannel channel = this.folder.getFile(MAP).openChannel();

        try (channel) {
            ByteBuffer heap = ByteBuffer.allocate(4);
            ByteBuffer direct = ByteBuffer.allocateDirect(4);

            Assertions.assertEquals(3L, channel.size());
            Assertions.assertEquals(2, channel.position(1L).read(heap.position(1)));
            Assertions.assertArrayEquals(new byte[]{0, 'a', 'p', 0}, heap.array());
            Assertions.assertEquals(3L, channel.position());
            Assertions.assertEquals(-1, channel.read(heap));
            Assertions.assertEquals(3, channel.position(0L).read(direct));
            Assertions.assertEquals('m', direct.get(0));
            Assertions.assertEquals(0, channel.read(ByteBuffer.allocate(0)));
            Assertions.assertThrows(IllegalArgumentException.class, () -> channel.position(-1L));
        }

        Assertions.assertFalse(channel.isOpen());
        Assertions.assertThrows(ClosedChannelException.class, () -> channel.read(ByteBuffer.allocate(1)));
        Assertions.assertThrows(ClosedChannelException.class, channel::position);
        Assertions.assertThrows(ClosedChannelException.class, channel::size);
    }

    @Test
    void open_channel_should_give_no_way_to_write() throws IOException {
        try (SeekableByteChannel channel = this.folder.getFile(MAP).openChannel()) {
            Assertions.assertFalse((Object) channel instanceof FileChannel);
            Assertions.assertThrows(NonWritableChannelException.class, () -> channel.write(ByteBuffer.allocate(1)));
            Assertions.assertThrows(NonWritableChannelException.class, () -> channel.truncate(0L));
        }

        Assertions.assertEquals("map", this.folder.getFile(MAP).readText());
    }

    @Test
    void open_channel_should_stay_open_when_a_reading_thread_is_interrupted() throws IOException {
        try (SeekableByteChannel channel = this.folder.getFile(MAP).openChannel()) {
            Thread.currentThread().interrupt();

            Assertions.assertEquals(3, channel.read(ByteBuffer.allocate(3)));
            Assertions.assertTrue(Thread.interrupted());
            Assertions.assertEquals(3, channel.position(0L).read(ByteBuffer.allocate(3)));
        }
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void write_should_fail_and_keep_the_file_while_a_channel_is_open() throws IOException {
        LocalFile file = this.folder.getFile(MAP);

        try (var ignored = file.openChannel()) {
            Assertions.assertThrows(IOException.class, () -> file.writeText("new"));
        }

        Assertions.assertEquals("map", file.readText());
        Assertions.assertEquals(List.of("a.scx"), listNames(this.root.resolve("maps")));
    }

    @Test
    void resolve_path_should_give_the_name_on_the_disk() throws IOException {
        Path self = LinkTestUtils.createFolderLink(this.root.resolve("self"), this.root);

        try {
            for (String text : List.of(MAP, "self/maps/a.scx", "self/self/x/../maps/a.scx")) {
                Assertions.assertEquals(this.root.resolve(MAP).toString(), this.folder.getFile(text).resolvePath(false).toString());
            }

            if (OperatingSystemUtils.isCurrentSystemWindows()) {
                Assertions.assertEquals(this.root.resolve(MAP).toString(), this.folder.getFile("MAPS/A.SCX").resolvePath(false).toString());
                Assertions.assertEquals("B.SCX", this.folder.getFile("maps/B.SCX").resolvePath(true).getFileName().toString());
            }
        } finally {
            Files.delete(self);
        }
    }

    @Test
    void resolve_path_should_give_a_hard_link_its_own_name() throws IOException {
        Files.createLink(this.root.resolve("h.txt"), this.root.resolve(MAP));

        Assertions.assertEquals("h.txt", this.folder.getFile("h.txt").resolvePath(false).getFileName().toString());
    }
}
