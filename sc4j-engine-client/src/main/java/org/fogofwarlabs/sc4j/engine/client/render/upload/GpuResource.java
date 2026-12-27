package org.fogofwarlabs.sc4j.engine.client.render.upload;

/**
 * Holds GPU data that an upload committed ({@link GpuPrepared#commit}), such as the textures of a sprite sheet ({@link SheetTextures}). It
 * belongs to the device it was committed on and is closed by its owner.
 */
public interface GpuResource extends AutoCloseable {
    /**
     * @return the bytes the device stores for the resource, in its stored formats
     */
    long getDeviceBytes();


    /**
     * Disposes resources: releases the GPU data. Closing again does nothing.
     */
    @Override
    void close();
}
