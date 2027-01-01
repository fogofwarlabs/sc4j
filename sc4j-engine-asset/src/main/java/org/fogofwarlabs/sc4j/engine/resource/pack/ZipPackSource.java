package org.fogofwarlabs.sc4j.engine.resource.pack;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.engine.resource.ResourceInput;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.io.InputStream;
import java.nio.channels.Channels;
import java.nio.channels.ReadableByteChannel;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Reads the files of an engine standard data pack from a zip archive whose root is the pack root.
 */
final class ZipPackSource implements PackSource {
    /**
     * Reads one entry of the archive from any offset: a stored entry seeks to the offset, a compressed entry is decompressed up to it.
     */
    private static final class EntryInput implements ResourceInput {
        private final @NotNull LocalFile archive;
        private final @NotNull ZipFile zip;
        private final @NotNull ZipEntry entry;

        private EntryInput(@NotNull LocalFile archive, @NotNull ZipFile zip, @NotNull ZipEntry entry) {
            this.archive = archive;
            this.zip     = zip;
            this.entry   = entry;
        }

        /**
         * @return the size of the file in bytes
         */
        @Override
        public long getSize() {
            return this.entry.getSize();
        }


        /**
         * Opens a channel that reads the file from an offset to its end. The caller closes the channel.
         *
         * @param offset the offset of the first byte to read, from {@code 0} to {@link #getSize()}
         * @return the opened channel
         * @throws IllegalArgumentException if the offset is negative or past the end of the file
         * @throws IOException              if the archive is closed or the entry cannot be opened or read up to the offset
         */
        @Override
        public @NotNull ReadableByteChannel openChannel(long offset) throws IOException {
            if (offset < 0 || offset > this.entry.getSize()) {
                throw Exceptions.newIllegalArgumentException("The offset {0} is outside the file of {1} bytes.", offset, this.entry.getSize());
            }

            InputStream input;

            try {
                input = this.zip.getInputStream(this.entry);
            } catch (IllegalStateException exception) {
                throw Exceptions.newIOException(exception, "The pack {0} is closed.", this.archive);
            }

            try {
                input.skipNBytes(offset);
            } catch (IOException | RuntimeException exception) {
                input.close();

                throw exception;
            }

            return Channels.newChannel(input);
        }
    }


    private final @NotNull LocalFile archive;
    private final @NotNull ZipFile zip;

    /**
     * Creates a {@link ZipPackSource} instance and opens the archive.
     *
     * @param archive the zip archive
     * @throws IOException if the archive cannot be opened
     */
    ZipPackSource(@NotNull LocalFile archive) throws IOException {
        this.archive = archive;
        this.zip     = new ZipFile(archive.resolvePath(false).toFile());
    }

    /**
     * @return the location of the pack, for diagnostics
     */
    @Override
    public @NotNull String getLocation() {
        return this.archive.getLocation();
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
        ZipEntry entry = this.getFileEntry(path);

        try (InputStream input = this.zip.getInputStream(entry)) {
            byte[] contents = input.readAllBytes();

            if (entry.getSize() >= 0 && contents.length != entry.getSize()) {
                throw Exceptions.newIOException("The pack file {0} of {1} is truncated.", path, this.archive);
            }

            return contents;
        }
    }

    /**
     * Opens one file of the pack for reads from any offset. A stored entry seeks to an offset; a compressed entry is decompressed from its
     * start up to the offset.
     *
     * @param path the pack path
     * @return the opened file
     * @throws IOException if the path is invalid, the pack has no such file or it cannot be read
     */
    @Override
    public @NotNull ResourceInput open(@NotNull String path) throws IOException {
        ZipEntry entry = this.getFileEntry(path);

        if (entry.getSize() < 0) {
            return ResourceInput.of(this.read(path));
        }

        return new EntryInput(this.archive, this.zip, entry);
    }

    private @NotNull ZipEntry getFileEntry(@NotNull String path) throws IOException {
        ZipEntry entry = this.zip.getEntry(PackSource.checkPath(path));

        if (entry == null || entry.isDirectory()) {
            throw Exceptions.newIOException("The pack {0} has no file {1}.", this.archive, path);
        }

        return entry;
    }


    /**
     * Closes the archive.
     *
     * @throws IOException if the archive cannot be closed
     */
    @Override
    public void close() throws IOException {
        this.zip.close();
    }
}
