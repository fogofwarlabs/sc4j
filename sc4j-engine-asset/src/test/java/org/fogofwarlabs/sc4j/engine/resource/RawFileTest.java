package org.fogofwarlabs.sc4j.engine.resource;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;

/**
 * Tests the contents of a raw resource file: the copy a reader may change, the read-only views and the contents a provider hands over.
 */
final class RawFileTest {
    private static final @NotNull String LOCATION = "pack!dialogs/menu.json";
    private static final @NotNull String TEXT = "{\"width\": 10}";

    @Test
    void get_contents_should_return_a_copy_that_leaves_the_file_as_it_is() {
        RawFile file = new RawFile(LOCATION, TEXT.getBytes(StandardCharsets.UTF_8));
        byte[] contents = file.getContents();

        contents[0] = '[';

        Assertions.assertEquals(TEXT, file.getText());
        Assertions.assertEquals(TEXT.length(), file.getLength());
        Assertions.assertEquals(LOCATION, file.getLocation());
    }

    @Test
    void the_views_read_the_contents_without_changing_them() throws IOException {
        RawFile file = RawFile.ofOwnedContents(LOCATION, TEXT.getBytes(StandardCharsets.UTF_8));
        ByteBuffer first = file.getContentBuffer();
        ByteBuffer second = file.getContentBuffer();

        first.get();

        Assertions.assertTrue(first.isReadOnly());
        Assertions.assertEquals(TEXT.length() - 1, first.remaining());
        Assertions.assertEquals(0, second.position(), "each view has its own position");
        Assertions.assertEquals(TEXT, StandardCharsets.UTF_8.decode(second).toString());

        try (InputStream stream = file.openStream()) {
            Assertions.assertEquals(TEXT, new String(stream.readAllBytes(), StandardCharsets.UTF_8));
        }

        Assertions.assertEquals(TEXT, file.getText());
    }
}
