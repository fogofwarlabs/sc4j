package org.fogofwarlabs.sc4j.engine.resource.pack;

import org.fogofwarlabs.sc4j.engine.resource.ResourceInput;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.channels.Channels;
import java.nio.channels.ReadableByteChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Tests that every pack source opens a file for reads from any offset with the bytes of the whole-file read, from a folder, stored and
 * compressed zip entries and class loader resources, and that a zip entry input fails with {@link IOException} after its archive closes.
 */
final class PackSourceTest {
    private static final @NotNull String ROOT = "pack";
    private static final @NotNull String STORED_PATH = "blocks/stored.bin";
    private static final @NotNull String DEFLATED_PATH = "blocks/deflated.bin";
    private static final int FILE_SIZE = 70_000;
    private static final int OFFSET = 65_537;

    private static byte @NotNull [] createContents() {
        byte[] contents = new byte[FILE_SIZE];

        for (int index = 0; index < contents.length; index++) {
            contents[index] = (byte) (index * 31 + index / 251);
        }

        return contents;
    }

    private static void writeFolder(@NotNull Path folder, byte @NotNull [] contents) throws IOException {
        Files.createDirectories(folder.resolve("blocks"));
        Files.write(folder.resolve(STORED_PATH), contents);
        Files.write(folder.resolve(DEFLATED_PATH), contents);
    }

    private static void writeArchive(@NotNull Path archive, @NotNull String prefix, byte @NotNull [] contents) throws IOException {
        CRC32 checksum = new CRC32();

        checksum.update(contents);

        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(archive))) {
            ZipEntry stored = new ZipEntry(prefix + STORED_PATH);

            stored.setMethod(ZipEntry.STORED);
            stored.setSize(contents.length);
            stored.setCompressedSize(contents.length);
            stored.setCrc(checksum.getValue());

            zip.putNextEntry(stored);
            zip.write(contents);
            zip.closeEntry();

            zip.putNextEntry(new ZipEntry(prefix + DEFLATED_PATH));
            zip.write(contents);
            zip.closeEntry();
        }
    }

    private static byte @NotNull [] readAll(@NotNull ReadableByteChannel channel) throws IOException {
        try (InputStream input = Channels.newInputStream(channel)) {
            return input.readAllBytes();
        }
    }

    private static void assertRanges(@NotNull PackSource source, byte @NotNull [] contents) throws IOException {
        for (String path : new String[]{STORED_PATH, DEFLATED_PATH}) {
            ResourceInput input = source.open(path);

            Assertions.assertEquals(contents.length, input.getSize(), path);
            Assertions.assertArrayEquals(source.read(path), readAll(input.openChannel(0)), path);
            Assertions.assertArrayEquals(Arrays.copyOfRange(contents, OFFSET, contents.length), readAll(input.openChannel(OFFSET)), path);
            Assertions.assertEquals(0, readAll(input.openChannel(contents.length)).length, path);
            Assertions.assertThrows(IllegalArgumentException.class, () -> input.openChannel(contents.length + 1), path);
        }

        Assertions.assertThrows(IOException.class, () -> source.open("blocks/missing.bin"));
        Assertions.assertThrows(IOException.class, () -> source.open("../outside.bin"));
    }

    @Test
    void open_should_read_folder_files_from_any_offset(@TempDir @NotNull Path folder) throws IOException {
        byte[] contents = createContents();

        writeFolder(folder, contents);

        try (PackSource source = PackSource.open(folder)) {
            assertRanges(source, contents);

            Assertions.assertThrows(IOException.class, () -> source.open("blocks"));
        }
    }

    @Test
    void open_should_read_stored_and_compressed_zip_entries_from_any_offset(@TempDir @NotNull Path folder) throws IOException {
        byte[] contents = createContents();
        Path archive = folder.resolve("pack.zip");

        writeArchive(archive, "", contents);

        ResourceInput input;

        try (PackSource source = PackSource.open(archive)) {
            assertRanges(source, contents);

            Assertions.assertThrows(IOException.class, () -> source.open("blocks"));

            input = source.open(STORED_PATH);
        }

        Assertions.assertThrows(IOException.class, () -> input.openChannel(0));
    }

    @Test
    void open_should_read_class_loader_resources_of_a_jar_and_a_folder_from_any_offset(@TempDir @NotNull Path folder) throws IOException {
        byte[] contents = createContents();
        Path archive = folder.resolve("mod.jar");
        Path classes = folder.resolve("classes");

        writeArchive(archive, ROOT + "/", contents);
        writeFolder(classes.resolve(ROOT), contents);

        for (Path location : new Path[]{archive, classes}) {
            try (URLClassLoader loader = new URLClassLoader(new URL[]{location.toUri().toURL()}, null);
                 PackSource source = PackSource.openResources(loader, ROOT)) {
                assertRanges(source, contents);
            }
        }
    }
}
