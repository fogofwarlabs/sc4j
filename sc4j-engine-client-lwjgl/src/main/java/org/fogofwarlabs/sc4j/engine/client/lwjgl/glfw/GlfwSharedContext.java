package org.fogofwarlabs.sc4j.engine.client.lwjgl.glfw;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.lwjgl.gl.GlGraphicsDevice;
import org.fogofwarlabs.sc4j.engine.client.render.GraphicsDevice;
import org.fogofwarlabs.sc4j.engine.client.render.SharedGraphicsContext;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.system.MemoryUtil;

/**
 * Holds an OpenGL context that shares the objects of a window's context, on a hidden window of its own. Attaching makes the context current
 * on the calling thread and creates its function table there; detaching waits for its commands and clears both. Its device counts its data
 * in the window device's memory.
 */
final class GlfwSharedContext implements SharedGraphicsContext {
    private final long handle;
    private final @NotNull GlGraphicsDevice device;

    private @Nullable Thread owner;
    private boolean closed;

    /**
     * Creates a {@link GlfwSharedContext} instance over the hidden window of a shared context.
     *
     * @param handle the window handle
     * @param group  the device of the window whose context objects are shared
     */
    GlfwSharedContext(long handle, @NotNull GlGraphicsDevice group) {
        this.handle = handle;
        this.device = new GlGraphicsDevice(group);

        this.owner  = null;
        this.closed = false;
    }

    /**
     * @return the device of the context, used only on the thread that attached it
     */
    @Override
    public @NotNull GraphicsDevice getDevice() {
        return this.device;
    }


    /**
     * Makes the context usable on the calling thread: makes it current and creates the thread's OpenGL function table.
     *
     * @throws IllegalStateException if the context is closed or attached to another thread
     */
    @Override
    public synchronized void attach() {
        Thread current = Thread.currentThread();

        if (this.closed || this.owner != null && this.owner != current) {
            throw Exceptions.newIllegalStateException("The shared context is closed or attached to another thread.");
        }

        this.owner = current;
        GLFW.glfwMakeContextCurrent(this.handle);
        GL.createCapabilities();
    }

    /**
     * Waits until the commands issued through the context completed, then releases it from the calling thread.
     */
    @Override
    public synchronized void detach() {
        if (this.owner != Thread.currentThread()) {
            return;
        }

        GL11C.glFinish();
        GL.setCapabilities(null);
        GLFW.glfwMakeContextCurrent(MemoryUtil.NULL);
        this.owner = null;
    }


    /**
     * Disposes resources: destroys the hidden window and its context; the shared objects stay with the window's context. Closing again does
     * nothing.
     */
    @Override
    public synchronized void close() {
        if (this.closed) {
            return;
        }

        this.closed = true;
        GLFW.glfwDestroyWindow(this.handle);
    }
}
