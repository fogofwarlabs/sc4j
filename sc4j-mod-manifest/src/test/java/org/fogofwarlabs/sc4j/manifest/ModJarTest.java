package org.fogofwarlabs.sc4j.manifest;

import org.fogofwarlabs.sc4j.manifest.test.TestJarUtils;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Tests an opened mod jar: its entries, its class files by the names of their entries and what stays readable after it is closed.
 */
final class ModJarTest {
    private static final @NotNull String TEXT_ENTRY = "org/example/text.txt";
    private static final @NotNull String CLASS_ENTRY = "org/example/Unit.class";

    private static byte @NotNull [] toBytes(@NotNull String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    private static @NotNull Path writeJar(@NotNull Path directory) throws IOException {
        Path jar = directory.resolve("example.jar");
        Map<String, byte[]> entries = new LinkedHashMap<>();

        entries.put(TEXT_ENTRY, toBytes("text"));
        entries.put(CLASS_ENTRY, toBytes("unit"));
        entries.put("module-info.class", toBytes("module"));
        entries.put("META-INF/versions/25/org/example/Unit.class", toBytes("other unit"));
        TestJarUtils.write(jar, entries);

        return jar;
    }

    @Test
    void get_class_files_should_hold_the_classes_without_module_and_versioned_classes(@TempDir @NotNull Path directory) throws IOException {
        Path path = writeJar(directory);

        try (ModJar jar = ModJar.open(path)) {
            Assertions.assertEquals(path, jar.getPath());
            Assertions.assertEquals(List.of("META-INF/versions/25/org/example/Unit.class", "module-info.class", CLASS_ENTRY, TEXT_ENTRY),
                                    List.copyOf(jar.getEntryNames()));
            Assertions.assertEquals(List.of("org/example/Unit"), List.copyOf(jar.getClassFiles().keySet()));
            Assertions.assertArrayEquals(toBytes("unit"), jar.getClassFiles().get("org/example/Unit"));
            Assertions.assertThrows(UnsupportedOperationException.class, () -> jar.getClassFiles().clear());
        }
    }

    @Test
    void open_entry_should_read_a_file_and_refuse_a_missing_one(@TempDir @NotNull Path directory) throws IOException {
        try (ModJar jar = ModJar.open(writeJar(directory));
             InputStream text = jar.openEntry(TEXT_ENTRY);
             InputStream unit = jar.openEntry(CLASS_ENTRY)) {
            Assertions.assertArrayEquals(toBytes("text"), text.readAllBytes());
            Assertions.assertArrayEquals(toBytes("unit"), unit.readAllBytes());
            Assertions.assertThrows(NoSuchFileException.class, () -> jar.openEntry("org/example"));
            Assertions.assertThrows(NoSuchFileException.class, () -> jar.openEntry("org/example/Missing.class"));
        }
    }

    @Test
    void a_folder_entry_is_no_file(@TempDir @NotNull Path directory) throws IOException {
        Path path = directory.resolve("folder.jar");

        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(path))) {
            zip.putNextEntry(new ZipEntry("org/"));
            zip.closeEntry();
        }

        try (ModJar jar = ModJar.open(path)) {
            Assertions.assertTrue(jar.getEntryNames().isEmpty());
        }
    }

    @Test
    void close_should_keep_the_class_files_that_were_read(@TempDir @NotNull Path directory) throws IOException {
        Path path = writeJar(directory);
        ModJar read = ModJar.open(path);
        ModJar unread = ModJar.open(path);

        read.getClassFiles();
        read.close();
        unread.close();

        try (InputStream unit = read.openEntry(CLASS_ENTRY)) {
            Assertions.assertArrayEquals(toBytes("unit"), unit.readAllBytes());
        }

        Assertions.assertThrows(IOException.class, () -> read.openEntry(TEXT_ENTRY));
        Assertions.assertThrows(IOException.class, unread::getClassFiles);
    }
}
