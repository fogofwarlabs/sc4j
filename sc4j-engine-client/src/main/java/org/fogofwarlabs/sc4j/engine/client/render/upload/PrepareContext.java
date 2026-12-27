package org.fogofwarlabs.sc4j.engine.client.render.upload;

import org.fogofwarlabs.sc4j.engine.client.render.GraphicsCapabilities;
import org.fogofwarlabs.sc4j.engine.client.render.GraphicsDevice;
import org.fogofwarlabs.sc4j.engine.client.render.TextureLayout;
import org.fogofwarlabs.sc4j.engine.client.render.TextureSpec;
import org.fogofwarlabs.sc4j.engine.resource.texel.ContentReadContext;
import org.jetbrains.annotations.NotNull;

import java.lang.foreign.MemorySegment;

/**
 * Holds what one preparation of an upload uses ({@link GpuPreparation#prepare}): the reads of its contents, which share files by key, the
 * device's capabilities and layouts, and staging memory. The shared values are dropped when the preparation ends, so a file it opened is not
 * kept while the upload waits for its commit; the arena and the staging memory live until the upload service closes the prepared upload. The
 * preparation does not close the context.
 */
public interface PrepareContext extends ContentReadContext {
    /**
     * @return the limits of the device the upload is committed on
     */
    @NotNull GraphicsCapabilities getCapabilities();

    /**
     * Creates a {@link TextureLayout} instance: how the device stores a texture of a spec ({@link GraphicsDevice#createLayout}).
     *
     * @param spec the spec
     * @return the created {@link TextureLayout} instance
     * @throws IllegalArgumentException if the size or the layer count is above the device's limits, or the device stores the format in no way
     */
    @NotNull TextureLayout createLayout(@NotNull TextureSpec spec);

    /**
     * Allocates native staging memory that lives until the prepared upload is closed.
     *
     * @param byteSize the number of bytes
     * @return the allocated memory
     * @throws IllegalArgumentException if the size is negative
     */
    @NotNull MemorySegment allocateStaging(long byteSize);
}
