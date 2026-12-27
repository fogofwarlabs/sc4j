package org.fogofwarlabs.sc4j.engine.client.render.upload;

import org.fogofwarlabs.sc4j.engine.client.render.GraphicsDevice;
import org.jetbrains.annotations.NotNull;

/**
 * Holds the staged data of a {@link GpuPreparation}, ready for a commit that creates and writes the GPU objects. The upload service commits it
 * once and closes it, committed or not.
 *
 * @param <T> the type of the committed resource
 */
public interface GpuPrepared<T extends GpuResource> extends AutoCloseable {
    /**
     * @return the bytes of native memory the prepared data holds until it is closed
     */
    long getStagedBytes();

    /**
     * Returns the bytes the committed resource will hold on the device.
     *
     * @return the bytes in the device's stored formats
     * @implSpec Returns {@link #getStagedBytes()}.
     */
    default long getDeviceBytes() {
        return this.getStagedBytes();
    }


    /**
     * Creates and writes the GPU objects of the resource. It runs on a thread that may use the device: the upload service's commit thread with
     * a shared context, or the render thread.
     *
     * @param device the device to create the objects on
     * @return the committed resource, owned by the caller
     * @throws IllegalStateException if the device fails
     */
    @NotNull T commit(@NotNull GraphicsDevice device);


    /**
     * Disposes resources: frees the staged data that the prepared upload allocated itself, committed or not. Closing again does nothing.
     */
    @Override
    void close();
}
