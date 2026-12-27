package org.fogofwarlabs.sc4j.engine.resource.pack;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.resource.ResourceInput;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.ReadableByteChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

/**
 * Reads the files of an engine standard data pack from a folder.
 */
final class FolderPackSource implements PackSource {
    /**
     * Reads one file of the folder from any offset; each channel seeks to its offset.
     */
    private static final class FileInput implements ResourceInput {
        private final @NotNull Path file;
        private final long size;

        private FileInput(@NotNull Path file, long size) {
            this.file = file;
            this.size = size;
        }

        /**
         * @return the size of the file in bytes
         */
        @Override
        public long getSize() {
            return this.size;
        }


        /**
         * Opens a channel that reads the file from an offset to its end. The caller closes the channel.
         *
         * @param offset the offset of the first byte to read, from {@code 0} to {@link #getSize()}
         * @return the opened channel
         * @throws IllegalArgumentException if the offset is negative or past the end of the file
         * @throws IOException              if the file cannot be opened
         */
        @Override
        public @NotNull ReadableByteChannel openChannel(long offset) throws IOException {
            if (offset < 0 || offset > this.size) {
                throw Exceptions.newIllegalArgumentException("The offset {0} is outside the file of {1} bytes.", offset, this.size);
            }

            FileChannel channel = FileChannel.open(this.file, StandardOpenOption.READ);

            try {
                return channel.position(offset);
            } catch (IOException | RuntimeException exception) {
                channel.close();

                throw exception;
            }
        }
    }


    private final @NotNull Path root;

    /**
     * Creates a {@link FolderPackSource} instance.
     *
     * @param root the pack folder
     */
    FolderPackSource(@NotNull Path root) {
        this.root = root;
    }

    /**
     * @return the location of the pack, for diagnostics
     */
    @Override
    public @NotNull String getLocation() {
        return this.root.toString();
    }


    /**
     * Reads one file of the pack.
     *
     * @param path the pack path
     * @return the file contents, in a new array the caller owns
     * @throws IOException if the path is invalid, the pack has no such file or it cannot be read
     */
    @Override
    public byte @NotNull [] read(@NotNull String path) throws IOException {
        return Files.readAllBytes(this.root.resolve(PackSource.checkPath(path)));
    }

    /**
     * Opens one file of the pack for reads from any offset.
     *
     * @param path the pack path
     * @return the opened file
     * @throws IOException if the path is invalid, the pack has no such file or it cannot be read
     */
    @Override
    public @NotNull ResourceInput open(@NotNull String path) throws IOException {
        Path file = this.root.resolve(PackSource.checkPath(path));

        if (!Files.isRegularFile(file)) {
            throw Exceptions.newIOException("The pack {0} has no file {1}.", this.root, path);
        }

        return new FileInput(file, Files.size(file));
    }


    /**
     * Closes the source; a folder holds nothing open.
     */
    @Override
    public void close() {
    }
}
