package org.fogofwarlabs.sc4j.engine.game;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.io.DigestUtils;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;

/**
 * Names the map of a game setup: a name for people, the size of the map contents and a digest of the contents to compare maps across machines.
 * The digest decides the map; the size lets a search pass over a file of another size without reading it. The mod's map loader reads the map
 * itself.
 */
public final class MapReference {
    /**
     * The digest algorithm of {@link #create}.
     */
    public static final @NotNull String DIGEST_ALGORITHM = DigestUtils.SHA_256;

    /**
     * Creates a {@link MapReference} instance of a map file: its name, the size of its contents and the {@value #DIGEST_ALGORITHM} digest of its
     * contents.
     *
     * @param name     the map name
     * @param contents the map file contents
     * @return the created {@link MapReference} instance
     */
    public static @NotNull MapReference create(@NotNull String name, byte @NotNull [] contents) {
        return new MapReference(name, contents.length, DigestUtils.sha256(contents));
    }

    /**
     * Creates a {@link MapReference} instance of a map file: its name, the size of its contents and the {@value #DIGEST_ALGORITHM} digest of its
     * contents, read in blocks.
     *
     * @param name the map name
     * @param file the map file
     * @return the created {@link MapReference} instance
     * @throws IOException if the file cannot be read
     */
    public static @NotNull MapReference create(@NotNull String name, @NotNull LocalFile file) throws IOException {
        try (InputStream input = file.openInput()) {
            return new MapReference(name, file.getSize(), DigestUtils.sha256(input));
        }
    }


    private final @NotNull String name;
    private final long size;
    private final byte @NotNull [] digest;

    /**
     * Creates a {@link MapReference} instance.
     *
     * @param name   the map name
     * @param size   the size of the map contents in bytes; {@code 0} for a map without contents
     * @param digest the digest of the map contents, copied; empty for a map without contents
     * @throws IllegalArgumentException if the size is negative
     */
    public MapReference(@NotNull String name, long size, byte @NotNull [] digest) {
        if (size < 0L) {
            throw Exceptions.newIllegalArgumentException("The map {0} has a negative size: {1}", name, size);
        }

        this.name   = name;
        this.size   = size;
        this.digest = digest.clone();
    }

    /**
     * @return the map name
     */
    public @NotNull String getName() {
        return this.name;
    }

    /**
     * @return the size of the map contents in bytes; {@code 0} for a map without contents
     */
    public long getSize() {
        return this.size;
    }

    /**
     * @return a copy of the digest of the map contents
     */
    public byte @NotNull [] getDigest() {
        return this.digest.clone();
    }


    /**
     * Checks whether another reference names the same map: the same name and digest. The size is not compared; the digest decides it.
     *
     * @param other the other reference
     * @return {@code true} if the name and the digest are equal, {@code false} otherwise
     */
    public boolean isSameMap(@NotNull MapReference other) {
        return this.name.equals(other.name) && Arrays.equals(this.digest, other.digest);
    }
}
