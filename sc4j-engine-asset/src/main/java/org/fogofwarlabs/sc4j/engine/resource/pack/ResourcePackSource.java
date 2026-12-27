package org.fogofwarlabs.sc4j.engine.resource.pack;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.resource.ResourceInput;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.net.URLConnection;
import java.nio.channels.Channels;
import java.nio.channels.ReadableByteChannel;

/**
 * Reads the files of an engine standard data pack from the resources of a class loader under a root path, such as a pack inside a mod's own jar.
 */
final class ResourcePackSource implements PackSource {
    /**
     * Reads one resource from any offset: each channel opens the resource and skips to its offset, which seeks in a stored jar entry and
     * decompresses a compressed one up to the offset.
     */
    private static final class LoaderInput implements ResourceInput {
        private final @NotNull ClassLoader loader;
        private final @NotNull String resource;
        private final long size;

        private LoaderInput(@NotNull ClassLoader loader, @NotNull String resource, long size) {
            this.loader   = loader;
            this.resource = resource;
            this.size     = size;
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
         * @throws IOException              if the resource cannot be opened or read up to the offset
         */
        @Override
        public @NotNull ReadableByteChannel openChannel(long offset) throws IOException {
            if (offset < 0 || offset > this.size) {
                throw Exceptions.newIllegalArgumentException("The offset {0} is outside the file of {1} bytes.", offset, this.size);
            }

            InputStream input = this.loader.getResourceAsStream(this.resource);

            if (input == null) {
                throw Exceptions.newIOException("The resource {0} is gone.", this.resource);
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


    private final @NotNull ClassLoader loader;
    private final @NotNull String root;

    /**
     * Creates a {@link ResourcePackSource} instance.
     *
     * @param loader the class loader whose resources hold the pack
     * @param root   the resource path of the pack root, a pack path without leading or trailing {@code /}
     * @throws IOException if the root is not a valid pack path
     */
    ResourcePackSource(@NotNull ClassLoader loader, @NotNull String root) throws IOException {
        this.loader = loader;
        this.root   = PackSource.checkPath(root);
    }

    /**
     * @return the location of the pack, for diagnostics
     */
    @Override
    public @NotNull String getLocation() {
        return "resources:" + this.root;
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
        String resource = this.root + "/" + PackSource.checkPath(path);

        try (InputStream input = this.loader.getResourceAsStream(resource)) {
            if (input == null) {
                throw Exceptions.newIOException("The pack {0} has no file {1}.", this.getLocation(), path);
            }

            return input.readAllBytes();
        }
    }

    /**
     * Opens one file of the pack for reads from any offset. A file of a folder or a stored jar entry seeks to an offset; a compressed jar
     * entry is decompressed from its start up to the offset. A resource whose size is unknown is read whole and served from memory.
     *
     * @param path the pack path
     * @return the opened file
     * @throws IOException if the path is invalid, the pack has no such file or it cannot be read
     */
    @Override
    public @NotNull ResourceInput open(@NotNull String path) throws IOException {
        String resource = this.root + "/" + PackSource.checkPath(path);
        URL url = this.loader.getResource(resource);

        if (url == null) {
            throw Exceptions.newIOException("The pack {0} has no file {1}.", this.getLocation(), path);
        }

        URLConnection connection = url.openConnection();

        connection.setUseCaches(false);

        try (InputStream input = connection.getInputStream()) {
            long size = connection.getContentLengthLong();

            return size >= 0 ? new LoaderInput(this.loader, resource, size) : ResourceInput.of(input.readAllBytes());
        }
    }


    /**
     * Closes the source; the class loader stays open.
     */
    @Override
    public void close() {
    }
}
