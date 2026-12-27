package org.fogofwarlabs.sc4j.engine.resource.texel;

import org.fogofwarlabs.sc4j.engine.resource.ResourceFiles;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * Names one file of one {@link ResourceFiles} instance as the key of its opened file in a {@link ContentReadContext}
 * ({@link ContentReadContext#openShared}).
 */
final class ResourceFileKey {
    private final @NotNull ResourceFiles files;
    private final @NotNull String path;

    /**
     * Creates a {@link ResourceFileKey} instance.
     *
     * @param files the files that hold the file, compared by identity
     * @param path  the path of the file
     */
    ResourceFileKey(@NotNull ResourceFiles files, @NotNull String path) {
        this.files = files;
        this.path  = path;
    }


    /**
     * Indicates whether some other object is "equal to" this one.
     *
     * @param other the reference object with which to compare
     * @return {@code true} if this object is the same as the other argument, {@code false} otherwise
     * @implSpec Two keys are equal when they name the same path of the same files instance.
     */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof ResourceFileKey key && this.files == key.files && this.path.equals(key.path);
    }

    /**
     * Returns a hash code value for the object.
     *
     * @return a hash code value for this object
     * @implSpec Combines the identity hash code of the files with the hash code of the path, consistent with {@link #equals(Object)}.
     */
    @Override
    public int hashCode() {
        return Objects.hash(System.identityHashCode(this.files), this.path);
    }
}
