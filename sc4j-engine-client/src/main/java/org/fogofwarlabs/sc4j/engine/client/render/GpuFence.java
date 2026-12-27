package org.fogofwarlabs.sc4j.engine.client.render;

/**
 * Marks the commands submitted to a {@link GraphicsDevice} before it ({@link GraphicsDevice#insertFence}); it is signaled once the GPU
 * completed them. A fence of a shared context is seen by every context that shares its data, so the frame loop can check uploads of a loader
 * thread without waiting for them.
 */
public interface GpuFence extends AutoCloseable {
    /**
     * Checks whether the commands before the fence completed, without waiting.
     *
     * @return {@code true} if the commands before the fence completed, {@code false} otherwise
     * @throws IllegalStateException if the fence is closed
     */
    boolean isSignaled();


    /**
     * Disposes resources: deletes the fence. Closing again does nothing.
     */
    @Override
    void close();
}
