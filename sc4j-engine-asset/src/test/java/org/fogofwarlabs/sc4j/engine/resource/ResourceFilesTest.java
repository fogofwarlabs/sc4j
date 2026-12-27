package org.fogofwarlabs.sc4j.engine.resource;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.channels.Channels;
import java.nio.channels.ReadableByteChannel;
import java.nio.charset.StandardCharsets;

/**
 * Tests that the default open of resource files serves the bytes of the whole-file read from any offset and as a whole.
 */
final class ResourceFilesTest {
    private static final @NotNull String PATH = "notes/first.txt";
    private static final byte @NotNull [] CONTENTS = "0123456789".getBytes(StandardCharsets.US_ASCII);
    private static final int OFFSET = 4;

    /**
     * Holds one file.
     */
    private static final class OneFile implements ResourceFiles {
        /**
         * @return the location of the files, for diagnostics
         */
        @Override
        public @NotNull String getLocation() {
            return "memory";
        }

        /**
         * Reads one file.
         *
         * @param path the path of the file
         * @return the file contents
         * @throws IOException if there is no such file
         */
        @Override
        public byte @NotNull [] read(@NotNull String path) throws IOException {
            if (!path.equals(PATH)) {
                throw Exceptions.newIOException("No file {0}.", path);
            }

            return CONTENTS.clone();
        }
    }


    /**
     * Creates an input that gives the contents through channels only.
     */
    private static @NotNull ResourceInput createInput(long size) {
        ResourceInput contents = ResourceInput.of(CONTENTS);

        return new ResourceInput() {
            @Override
            public long getSize() {
                return size;
            }

            @Override
            public @NotNull ReadableByteChannel openChannel(long offset) throws IOException {
                return contents.openChannel(offset);
            }
        };
    }

    private static byte @NotNull [] readAll(@NotNull ReadableByteChannel channel) throws IOException {
        try (InputStream input = Channels.newInputStream(channel)) {
            return input.readAllBytes();
        }
    }

    @Test
    void open_should_serve_the_read_bytes_from_an_offset() throws IOException {
        ResourceInput input = new OneFile().open(PATH);

        Assertions.assertEquals(CONTENTS.length, input.getSize());
        Assertions.assertArrayEquals(CONTENTS, readAll(input.openChannel(0)));
        Assertions.assertEquals("456789", new String(readAll(input.openChannel(OFFSET)), StandardCharsets.US_ASCII));
        Assertions.assertEquals(0, readAll(input.openChannel(CONTENTS.length)).length);
        Assertions.assertThrows(IOException.class, () -> new OneFile().open("missing.txt"));
    }

    @Test
    void read_all_bytes_should_give_the_contents_from_memory_and_from_a_channel() throws IOException {
        ResourceInput memory = ResourceInput.of(CONTENTS);
        ResourceInput channels = createInput(CONTENTS.length);

        Assertions.assertArrayEquals(CONTENTS, memory.readAllBytes());
        Assertions.assertArrayEquals(CONTENTS, channels.readAllBytes());
        Assertions.assertThrows(IOException.class, () -> createInput(CONTENTS.length + 1).readAllBytes(), "the file ends before its size");
        Assertions.assertThrows(IOException.class, () -> createInput(Integer.MAX_VALUE + 1L).readAllBytes(), "the size does not fit an array");
    }

    @Test
    void open_channel_should_reject_offsets_outside_the_file() {
        ResourceInput input = ResourceInput.of(CONTENTS);

        Assertions.assertThrows(IllegalArgumentException.class, () -> input.openChannel(-1));
        Assertions.assertThrows(IllegalArgumentException.class, () -> input.openChannel(CONTENTS.length + 1));
    }

    @Test
    void open_channel_should_give_independent_channels() throws IOException {
        ResourceInput input = ResourceInput.of(CONTENTS);

        try (ReadableByteChannel first = input.openChannel(0); ReadableByteChannel second = input.openChannel(OFFSET)) {
            ByteBuffer firstBytes = ByteBuffer.allocate(2);
            ByteBuffer secondBytes = ByteBuffer.allocate(2);

            first.read(firstBytes);
            second.read(secondBytes);

            Assertions.assertEquals("01", new String(firstBytes.array(), StandardCharsets.US_ASCII));
            Assertions.assertEquals("45", new String(secondBytes.array(), StandardCharsets.US_ASCII));
        }
    }
}
