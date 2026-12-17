package org.fogofwarlabs.sc4j.engine.client.render;

import org.fogofwarlabs.sc4j.base.work.ThreadBinding;
import org.jetbrains.annotations.NotNull;

/**
 * Creates and fills GPU data on a loader thread while the frame loop draws ({@link GraphicsDevice#createSharedContext}). Textures, texture
 * arrays, texture buffers and shader programs created through it belong to both devices; canvases, vertex buffers, render targets and passes
 * stay with the device that created them.
 * <p>
 * The loader thread attaches the context, works on {@link #getDevice()} and detaches it; the frame loop uses the uploaded data only after the
 * loader detached. A dedicated thread of the work service attaches and detaches it around its body when its spec binds the context
 * ({@link org.fogofwarlabs.sc4j.base.work.ThreadSpec#withBinding}).
 */
public interface SharedGraphicsContext extends ThreadBinding, AutoCloseable {
    /**
     * @return the device of the context, used only on the thread that attached it
     */
    @NotNull GraphicsDevice getDevice();


    /**
     * Makes the context usable on the calling thread.
     *
     * @throws IllegalStateException if the context is closed or attached to another thread
     */
    @Override
    void attach();

    /**
     * Waits until the commands issued through the context completed, then releases it from the calling thread.
     */
    @Override
    void detach();


    /**
     * Disposes resources: releases the context; the shared data stays with the main device. Closing again does nothing.
     */
    @Override
    void close();
}
