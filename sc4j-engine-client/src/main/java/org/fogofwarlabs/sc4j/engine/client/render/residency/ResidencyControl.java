package org.fogofwarlabs.sc4j.engine.client.render.residency;

import org.fogofwarlabs.sc4j.engine.client.render.GraphicsCapabilities;
import org.fogofwarlabs.sc4j.engine.client.render.upload.UploadPriority;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Gives a {@link ResidencyPolicy} the state of its pool and the actions it takes: the frame, the resident and pending bytes, the device's
 * capabilities, the least recently used entry, evictions and requests. Entries are ordered by their last use; entries used in the same frame are
 * ordered by their first use in it.
 */
public interface ResidencyControl {
    /**
     * @return the frame counter of the residency ({@link Residency#beginFrame})
     */
    long getFrame();

    /**
     * @return the bytes the pool's resident entries hold on the device
     */
    long getResidentBytes();

    /**
     * @return the bytes the pool's pending uploads will hold on the device, as far as they are known
     */
    long getPendingBytes();

    /**
     * @return the limits of the device, such as the formats it stores natively ({@link GraphicsCapabilities#isNative})
     */
    @NotNull GraphicsCapabilities getCapabilities();


    /**
     * Finds the resident entry used least recently.
     *
     * @param includeCurrentFrame {@code true} to consider entries used in the current frame, {@code false} to skip them
     * @return the entry, or {@code null} if no resident entry is considered
     */
    @Nullable ResidentEntry findLeastRecentlyUsed(boolean includeCurrentFrame);

    /**
     * Evicts an entry: releases its GPU resources; it is requested again at its next acquire.
     *
     * @param entry the entry of the pool
     * @throws IllegalArgumentException if the entry belongs to another pool
     */
    void evict(@NotNull ResidentEntry entry);

    /**
     * Requests an entry: uploads what it misses, or raises the priority of its pending upload.
     *
     * @param entry    the entry of the pool
     * @param priority the priority of the upload
     * @throws IllegalArgumentException if the entry belongs to another pool
     */
    void request(@NotNull ResidentEntry entry, @NotNull UploadPriority priority);
}
