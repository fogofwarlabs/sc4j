package org.fogofwarlabs.sc4j.engine.game;

import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Tests that a {@link MapReference} holds the size and the digest of the map contents.
 */
final class MapReferenceTest {
    private static final @NotNull String MAP_NAME = "map.json";

    @Test
    void create_should_take_the_size_and_digest_of_the_contents_or_the_file(@TempDir @NotNull Path folder) throws IOException {
        byte[] contents = "map contents".getBytes(StandardCharsets.US_ASCII);
        Path file = Files.write(folder.resolve(MAP_NAME), contents);
        MapReference fromContents = MapReference.create(MAP_NAME, contents);
        MapReference fromFile = MapReference.create(MAP_NAME, LocalFile.of(file));

        Assertions.assertEquals(contents.length, fromContents.getSize());
        Assertions.assertEquals(contents.length, fromFile.getSize());
        Assertions.assertArrayEquals(fromContents.getDigest(), fromFile.getDigest());
        Assertions.assertTrue(fromContents.isSameMap(fromFile));
    }

    @Test
    void map_reference_refuses_a_negative_size() {
        Assertions.assertThrows(IllegalArgumentException.class, () -> new MapReference(MAP_NAME, -1L, new byte[0]));
    }
}
