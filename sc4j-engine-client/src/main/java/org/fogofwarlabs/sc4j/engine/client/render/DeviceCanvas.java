package org.fogofwarlabs.sc4j.engine.client.render;

/**
 * Holds a {@link Canvas} created by a {@link GraphicsDevice} ({@link GraphicsDevice#createCanvas}): it draws the device's textures into the
 * device's render targets and owns device resources of its own until it is closed.
 */
public interface DeviceCanvas extends Canvas, AutoCloseable {
    /**
     * Disposes resources: releases the canvas's own programs, buffers and textures. Closing again does nothing.
     */
    @Override
    void close();
}
