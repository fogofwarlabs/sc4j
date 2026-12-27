package org.fogofwarlabs.sc4j.engine.client.render.image;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.render.GpuFence;

/**
 * Holds a {@link GpuFence} of an {@link ImageGraphicsDevice}, which runs its commands when they are issued: it is signaled from the start.
 */
final class ImageFence implements GpuFence {
    private boolean closed;

    /**
     * Creates an {@link ImageFence} instance.
     */
    ImageFence() {
        this.closed = false;
    }

    /**
     * Checks whether the commands before the fence completed, without waiting.
     *
     * @return {@code true}: the software device completes its commands when they are issued
     * @throws IllegalStateException if the fence is closed
     */
    @Override
    public boolean isSignaled() {
        if (this.closed) {
            throw Exceptions.newIllegalStateException("The fence is closed.");
        }

        return true;
    }


    /**
     * Disposes resources: a software fence holds none. Closing again does nothing.
     */
    @Override
    public void close() {
        this.closed = true;
    }
}
