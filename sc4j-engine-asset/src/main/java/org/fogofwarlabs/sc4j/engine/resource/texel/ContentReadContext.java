package org.fogofwarlabs.sc4j.engine.resource.texel;

import org.fogofwarlabs.sc4j.engine.resource.ResourceFiles;
import org.fogofwarlabs.sc4j.engine.resource.ResourceInput;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.lang.foreign.Arena;
import java.util.concurrent.Callable;

/**
 * Holds what the reads of {@link ByteContent} share while they run: an arena for the memory they read into, and values shared by key, such
 * as a file that several layers of a sheet read. Safe on several threads at once. Closing the context closes its arena and drops its shared
 * values.
 */
public interface ContentReadContext extends AutoCloseable {
    /**
     * Opens a context of its own, for readers without a graphics device such as tools, tests and CPU readers of pixels.
     *
     * @return the opened context; the caller closes it
     */
    static @NotNull ContentReadContext open() {
        return new StandaloneReadContext();
    }


    /**
     * @return the arena for memory that lives as long as this context, shared by all threads
     */
    @NotNull Arena getArena();

    /**
     * Returns a value shared by key, loading it at the first call for the key. The loader runs once per key while it succeeds; a failed
     * load is tried again at the next call.
     *
     * @param <T>    the type of the value
     * @param key    the key of the value, compared by {@link Object#equals}
     * @param loader loads the value
     * @return the value
     * @throws IllegalStateException if the context is closed
     * @throws IOException           if the loader fails
     */
    <T> @NotNull T getShared(@NotNull Object key, @NotNull Callable<T> loader) throws IOException;

    /**
     * Opens a resource file once per context ({@link ResourceFiles#open}). The contents of the file's ranges ({@link ByteContent#ofResource}) read
     * the same opened file, so a loader that parses a file here shares it with the reads of its levels.
     *
     * @param files the files that hold the file, the same instance for a shared file
     * @param path  the path of the file
     * @return the opened file
     * @throws IllegalStateException if the context is closed
     * @throws IOException           if the file cannot be opened
     */
    default @NotNull ResourceInput openShared(@NotNull ResourceFiles files, @NotNull String path) throws IOException {
        return this.getShared(new ResourceFileKey(files, path), () -> files.open(path));
    }


    /**
     * Closes the arena and drops the shared values.
     */
    @Override
    void close();
}
