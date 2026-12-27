package org.fogofwarlabs.sc4j.engine.client.render.upload;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.render.GraphicsCapabilities;
import org.fogofwarlabs.sc4j.engine.client.render.GraphicsDevice;
import org.fogofwarlabs.sc4j.engine.client.render.TextureLayout;
import org.fogofwarlabs.sc4j.engine.client.render.TextureSpec;
import org.fogofwarlabs.sc4j.engine.resource.texel.ContentReadContext;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.util.concurrent.Callable;

/**
 * Holds the reads, the layouts and the staging memory of one preparation of an {@link UploadService}: an arena that lives until the context is
 * closed, and a read context of its own for the shared values, which {@link #endReads()} drops before.
 */
final class UploadPrepareContext implements PrepareContext {
    /**
     * The alignment of staging memory in bytes, enough for every texel format and vector reads.
     */
    private static final long STAGING_ALIGNMENT = 16;

    private final @NotNull GraphicsDevice device;

    private final @NotNull Arena arena;
    private final @NotNull ContentReadContext reads;

    /**
     * Creates a {@link UploadPrepareContext} instance with an arena and a read context of its own.
     *
     * @param device the device the upload is committed on
     */
    UploadPrepareContext(@NotNull GraphicsDevice device) {
        this.device = device;

        this.arena = Arena.ofShared();
        this.reads = ContentReadContext.open();
    }

    /**
     * @return the arena for memory that lives as long as this context, shared by all threads
     */
    @Override
    public @NotNull Arena getArena() {
        return this.arena;
    }

    /**
     * @return the limits of the device the upload is committed on
     */
    @Override
    public @NotNull GraphicsCapabilities getCapabilities() {
        return this.device.getCapabilities();
    }


    /**
     * Returns a value shared by key, loading it at the first call for the key. The loader runs once per key while it succeeds; a failed
     * load is tried again at the next call.
     *
     * @param <T>    the type of the value
     * @param key    the key of the value, compared by {@link Object#equals}
     * @param loader loads the value
     * @return the value
     * @throws IllegalStateException if the preparation ended or the context is closed
     * @throws IOException           if the loader fails
     */
    @Override
    public <T> @NotNull T getShared(@NotNull Object key, @NotNull Callable<T> loader) throws IOException {
        return this.reads.getShared(key, loader);
    }

    /**
     * Creates a {@link TextureLayout} instance: how the device stores a texture of a spec ({@link GraphicsDevice#createLayout}).
     *
     * @param spec the spec
     * @return the created {@link TextureLayout} instance
     * @throws IllegalArgumentException if the size or the layer count is above the device's limits, or the device stores the format in no way
     */
    @Override
    public @NotNull TextureLayout createLayout(@NotNull TextureSpec spec) {
        return this.device.createLayout(spec);
    }

    /**
     * Allocates native staging memory that lives until the prepared upload is closed.
     *
     * @param byteSize the number of bytes
     * @return the allocated memory
     * @throws IllegalArgumentException if the size is negative
     */
    @Override
    public @NotNull MemorySegment allocateStaging(long byteSize) {
        if (byteSize < 0) {
            throw Exceptions.newIllegalArgumentException("Invalid staging size: {0}", byteSize);
        }

        return this.arena.allocate(byteSize, STAGING_ALIGNMENT);
    }

    /**
     * Drops the shared values once the preparation ended; the arena and the staging memory stay.
     */
    void endReads() {
        this.reads.close();
    }


    /**
     * Closes the arena and drops the shared values; a closed context ignores the call.
     */
    @Override
    public void close() {
        this.reads.close();

        if (this.arena.scope().isAlive()) {
            this.arena.close();
        }
    }
}
