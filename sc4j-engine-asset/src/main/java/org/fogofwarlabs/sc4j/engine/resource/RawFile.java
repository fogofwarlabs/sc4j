package org.fogofwarlabs.sc4j.engine.resource;

import org.jetbrains.annotations.NotNull;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;

/**
 * Holds the contents of a resource file that the engine does not read itself, such as a dialog definition that a client reads with its own
 * reader ({@link ResourceTypes#FILE}).
 * <p>
 * A reader that only reads the contents takes a read-only view of them ({@link #getContentBuffer()}, {@link #openStream()}) instead of a copy
 * ({@link #getContents()}); a provider that read the contents into an array of its own hands it over without a copy
 * ({@link #ofOwnedContents}).
 */
public final class RawFile {
    /**
     * Creates a {@link RawFile} instance that takes the contents over without a copy: the caller hands the array over and does not change it
     * afterwards.
     *
     * @param location the location of the file, for diagnostics
     * @param contents the file contents, which the file keeps
     * @return the created {@link RawFile} instance
     */
    public static @NotNull RawFile ofOwnedContents(@NotNull String location, byte @NotNull [] contents) {
        return new RawFile(location, contents, true);
    }


    private final @NotNull String location;
    private final byte @NotNull [] contents;

    /**
     * Creates a {@link RawFile} instance.
     *
     * @param location the location of the file, for diagnostics
     * @param contents the file contents; the file keeps a copy
     */
    public RawFile(@NotNull String location, byte @NotNull [] contents) {
        this(location, contents, false);
    }

    private RawFile(@NotNull String location, byte @NotNull [] contents, boolean owned) {
        this.location = location;
        this.contents = owned ? contents : contents.clone();
    }

    /**
     * @return the location of the file, for diagnostics
     */
    public @NotNull String getLocation() {
        return this.location;
    }

    /**
     * @return the length of the file contents in bytes
     */
    public int getLength() {
        return this.contents.length;
    }

    /**
     * @return a copy of the file contents
     */
    public byte @NotNull [] getContents() {
        return this.contents.clone();
    }

    /**
     * @return a read-only view of the file contents, positioned at their start; each call returns a new view
     */
    public @NotNull ByteBuffer getContentBuffer() {
        return ByteBuffer.wrap(this.contents).asReadOnlyBuffer();
    }

    /**
     * @return the file contents decoded as UTF-8 text
     */
    public @NotNull String getText() {
        return new String(this.contents, StandardCharsets.UTF_8);
    }


    /**
     * Opens a stream that reads the file contents from their start without a copy; it needs no closing.
     *
     * @return the stream
     */
    public @NotNull InputStream openStream() {
        return new ByteArrayInputStream(this.contents);
    }
}
