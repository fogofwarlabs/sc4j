package org.fogofwarlabs.sc4j.engine.client.lwjgl.gl;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.render.GpuFence;

import static org.lwjgl.opengl.GL33C.*;

/**
 * Holds an OpenGL sync object of a {@link GlGraphicsDevice}: the {@link GpuFence} of the OpenGL device. Contexts that share objects share it,
 * so a thread with any context of the share group checks and deletes it.
 */
final class GlGpuFence implements GpuFence {
    private final long sync;

    private boolean signaled;
    private boolean closed;

    /**
     * Creates a {@link GlGpuFence} instance: inserts a sync object after the commands issued so far on the current context.
     *
     * @throws IllegalStateException if the context makes no sync object
     */
    GlGpuFence() {
        this.sync = glFenceSync(GL_SYNC_GPU_COMMANDS_COMPLETE, 0);

        if (this.sync == 0) {
            throw Exceptions.newIllegalStateException("The OpenGL context made no fence.");
        }

        this.signaled = false;
        this.closed   = false;
    }

    /**
     * Checks whether the commands before the fence completed, without waiting.
     *
     * @return {@code true} if the commands before the fence completed, {@code false} otherwise
     * @throws IllegalStateException if the fence is closed
     */
    @Override
    public boolean isSignaled() {
        if (this.closed) {
            throw Exceptions.newIllegalStateException("The fence is closed.");
        }

        if (!this.signaled) {
            this.signaled = glGetSynci(this.sync, GL_SYNC_STATUS, null) == GL_SIGNALED;
        }

        return this.signaled;
    }


    /**
     * Disposes resources: deletes the sync object. Closing again does nothing.
     */
    @Override
    public void close() {
        if (this.closed) {
            return;
        }

        this.closed = true;

        glDeleteSync(this.sync);
    }
}
