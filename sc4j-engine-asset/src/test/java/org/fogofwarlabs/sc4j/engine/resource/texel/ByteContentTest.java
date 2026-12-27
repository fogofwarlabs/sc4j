package org.fogofwarlabs.sc4j.engine.resource.texel;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.resource.ResourceFiles;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Tests that resident and file contents give the same bytes, also read at once from several threads, and that a read context loads a
 * shared value once and closes its arena.
 */
final class ByteContentTest {
    private static final @NotNull String PATH = "sheets/knight.bin";
    private static final int FILE_SIZE = 256;
    private static final int OFFSET = 40;
    private static final int SIZE = 100;
    private static final int THREADS = 4;
    private static final int READS = 16;

    /**
     * Holds one file and counts its reads.
     */
    private static final class OneFile implements ResourceFiles {
        private final byte @NotNull [] contents;
        private final @NotNull AtomicInteger reads;

        private OneFile(byte @NotNull [] contents) {
            this.contents = contents;
            this.reads    = new AtomicInteger();
        }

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

            this.reads.incrementAndGet();

            return this.contents.clone();
        }
    }


    private static byte @NotNull [] createFile() {
        byte[] bytes = new byte[FILE_SIZE];

        for (int index = 0; index < bytes.length; index++) {
            bytes[index] = (byte) (index * 7);
        }

        return bytes;
    }

    private static @NotNull String load(@NotNull AtomicInteger loads, @NotNull String value) {
        loads.incrementAndGet();

        return value;
    }

    private static byte @NotNull [] read(@NotNull ByteContent content, @NotNull ContentReadContext context) throws IOException {
        MemorySegment destination = context.getArena().allocate(content.getByteSize());

        content.readInto(context, destination);

        return destination.toArray(ValueLayout.JAVA_BYTE);
    }

    @Test
    void copied_wrapped_and_file_contents_should_give_the_same_bytes() throws IOException {
        byte[] file = createFile();
        byte[] range = Arrays.copyOfRange(file, OFFSET, OFFSET + SIZE);
        ByteContent copied = ByteContent.copyOf(range);
        ByteContent wrapped = ByteContent.wrap(MemorySegment.ofArray(range.clone()));
        ByteContent resource = ByteContent.ofResource(new OneFile(file), PATH, OFFSET, SIZE);

        range[0] ^= 1;

        try (ContentReadContext context = ContentReadContext.open()) {
            byte[] expected = Arrays.copyOfRange(file, OFFSET, OFFSET + SIZE);

            Assertions.assertArrayEquals(expected, read(copied, context), "the copy keeps its own bytes");
            Assertions.assertArrayEquals(expected, read(wrapped, context));
            Assertions.assertArrayEquals(expected, read(resource, context));
            Assertions.assertNotNull(copied.findSegment());
            Assertions.assertNull(resource.findSegment());
            Assertions.assertEquals(SIZE, resource.getByteSize());
        }
    }

    @Test
    void read_into_should_reject_a_range_past_the_file_and_a_small_destination() throws IOException {
        OneFile files = new OneFile(createFile());

        try (ContentReadContext context = ContentReadContext.open()) {
            Assertions.assertThrows(IOException.class, () -> read(ByteContent.ofResource(files, PATH, FILE_SIZE - 1, 2), context));
            Assertions.assertThrows(IllegalArgumentException.class,
                                    () -> ByteContent.copyOf(new byte[2]).readInto(context, context.getArena().allocate(1)));
        }
    }

    @Test
    void read_into_should_give_the_same_bytes_from_several_threads_and_open_the_file_once() throws Exception {
        byte[] file = createFile();
        OneFile files = new OneFile(file);
        ByteContent resource = ByteContent.ofResource(files, PATH, OFFSET, SIZE);
        byte[] expected = Arrays.copyOfRange(file, OFFSET, OFFSET + SIZE);

        try (ContentReadContext context = ContentReadContext.open(); ExecutorService executor = Executors.newFixedThreadPool(THREADS)) {
            List<Future<byte[]>> reads = new ArrayList<>();

            for (int index = 0; index < READS; index++) {
                reads.add(executor.submit(() -> read(resource, context)));
            }

            for (Future<byte[]> future : reads) {
                Assertions.assertArrayEquals(expected, future.get());
            }
        }

        Assertions.assertEquals(1, files.reads.get(), "one open per context");
    }

    @Test
    void open_shared_should_share_one_opened_file_with_the_ranges_of_the_file() throws IOException {
        byte[] file = createFile();
        OneFile files = new OneFile(file);
        ByteContent resource = ByteContent.ofResource(files, PATH, OFFSET, SIZE);

        try (ContentReadContext context = ContentReadContext.open()) {
            Assertions.assertArrayEquals(file, context.openShared(files, PATH).readAllBytes());
            Assertions.assertArrayEquals(Arrays.copyOfRange(file, OFFSET, OFFSET + SIZE), read(resource, context));
            Assertions.assertSame(context.openShared(files, PATH), context.openShared(files, PATH));
            Assertions.assertThrows(IOException.class, () -> context.openShared(files, "missing.bin"));
        }

        Assertions.assertEquals(1, files.reads.get(), "one open per context");
    }

    @Test
    void get_shared_should_load_once_per_context_and_close_should_close_the_arena() throws IOException {
        AtomicInteger loads = new AtomicInteger();
        ContentReadContext context = ContentReadContext.open();
        Arena arena = context.getArena();

        Assertions.assertEquals("value", context.getShared("key", () -> load(loads, "value")));
        Assertions.assertEquals("value", context.getShared("key", () -> load(loads, "other")));
        Assertions.assertEquals(1, loads.get());

        context.close();
        context.close();

        Assertions.assertFalse(arena.scope().isAlive());
        Assertions.assertThrows(IllegalStateException.class, () -> context.getShared("key", () -> "value"));
    }
}
