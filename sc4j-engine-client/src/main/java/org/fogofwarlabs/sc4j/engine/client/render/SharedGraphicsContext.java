package org.fogofwarlabs.sc4j.engine.client.render;

import org.jetbrains.annotations.NotNull;

/**
 * Lets another thread create and fill GPU data while the frame loop draws ({@link GraphicsDevice#createSharedContext}), for a loader thread
 * that uploads large textures. Textures, texture arrays, texture buffers and shader programs created through it belong to both devices;
 * canvases, vertex buffers, render targets and passes stay with the device that created them.
 * <p>
 * The loader thread attaches the context, works on {@link #getDevice()}, and detaches it; the frame loop uses the uploaded data only after the
 * loader detached.
 */
public interface SharedGraphicsContext extends AutoCloseable {
    /**
     * @return the device of the context, used only on the thread that attached it
     */
    @NotNull GraphicsDevice getDevice();


    /**
     * Makes the context usable on the calling thread.
     *
     * @throws IllegalStateException if the context is closed or attached to another thread
     */
    void attach();

    /**
     * Waits until the commands issued through the context completed, then releases it from the calling thread.
     */
    void detach();


    /**
     * Disposes resources: releases the context; the shared data stays with the main device. Closing again does nothing.
     */
    @Override
    void close();
}
