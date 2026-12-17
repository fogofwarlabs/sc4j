package org.fogofwarlabs.sc4j.engine.client.render;

/**
 * Draws the textures of a {@link GraphicsDevice} into its render targets as a {@link Canvas} ({@link GraphicsDevice#createCanvas}) and owns
 * device resources until it is closed.
 */
public interface DeviceCanvas extends Canvas, AutoCloseable {
    /**
     * Disposes resources: releases the canvas's own programs, buffers and textures. Closing again does nothing.
     */
    @Override
    void close();
}
