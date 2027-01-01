package org.fogofwarlabs.sc4j.base.io;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.EOFException;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.SeekableByteChannel;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Tests that a block is read from its position to the end of the buffer.
 */
final class ChannelUtilsTest {
    @Test
    void read_fully_should_fill_the_rest_of_the_buffer(@TempDir @NotNull Path folder) throws IOException {
        Path file = Files.write(folder.resolve("file"), new byte[]{1, 2, 3, 4});
        ByteBuffer block = ByteBuffer.allocate(3).put((byte) 9);

        try (SeekableByteChannel channel = Files.newByteChannel(file)) {
            ChannelUtils.readFully(channel, 1L, block);

            Assertions.assertArrayEquals(new byte[]{9, 2, 3}, block.array());
        }
    }

    @Test
    void read_fully_should_fail_when_the_channel_ends_early(@TempDir @NotNull Path folder) throws IOException {
        Path file = Files.write(folder.resolve("file"), new byte[]{1, 2, 3});

        try (SeekableByteChannel channel = Files.newByteChannel(file)) {
            EOFException exception = Assertions.assertThrows(EOFException.class, () -> ChannelUtils.readFully(channel, 2L, ByteBuffer.allocate(4)));

            Assertions.assertEquals("The channel ends 3 bytes too early.", exception.getMessage());
        }
    }
}
