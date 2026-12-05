package org.fogofwarlabs.sc4j.engine.client.lwjgl.gl;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.render.GraphicsDevice;
import org.fogofwarlabs.sc4j.engine.client.render.RenderTarget;
import org.fogofwarlabs.sc4j.engine.client.render.Texture;
import org.fogofwarlabs.sc4j.engine.client.render.TextureFormat;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.ByteBuffer;

import static org.lwjgl.opengl.GL33C.*;

/**
 * Holds an OpenGL framebuffer object, or the window's default framebuffer, of a {@link GlGraphicsDevice}: the {@link RenderTarget} of the
 * OpenGL device. Its draw buffers are its set color targets in index order, unset ones written nowhere. Pixel rectangles count rows from the top;
 * the OpenGL calls count them from the bottom of the framebuffer.
 */
final class GlRenderTarget implements RenderTarget {
    private static final int RGBA_BYTES = 4;

    private static final int WINDOW_FRAMEBUFFER = 0;

    private final @NotNull GlGraphicsDevice device;
    private final int framebuffer;

    private final @Nullable GlTexture @NotNull [] colorTargets;
    private int @NotNull [] drawBuffers;

    private boolean closed;

    /**
     * Creates a {@link GlRenderTarget} instance.
     *
     * @param device the device
     * @param window whether it is the window's default framebuffer, else a new framebuffer object without color targets
     */
    GlRenderTarget(@NotNull GlGraphicsDevice device, boolean window) {
        this.device      = device;
        this.framebuffer = window ? WINDOW_FRAMEBUFFER : glGenFramebuffers();

        this.colorTargets = new GlTexture[GraphicsDevice.MAXIMUM_COLOR_TARGETS];
        this.drawBuffers  = new int[0];

        this.closed = false;
    }

    /**
     * @return {@code true} if this is the window's target, {@code false} if it draws into textures
     */
    @Override
    public boolean isWindow() {
        return this.framebuffer == WINDOW_FRAMEBUFFER;
    }

    /**
     * @return the width in pixels: the window's framebuffer width, or the width of color target {@code 0} ({@code 0} without one)
     */
    @Override
    public int getWidth() {
        GlTexture first = this.colorTargets[0];

        return this.isWindow() ? this.device.getWindowWidth() : first == null ? 0 : first.getWidth();
    }

    /**
     * @return the height in pixels: the window's framebuffer height, or the height of color target {@code 0} ({@code 0} without one)
     */
    @Override
    public int getHeight() {
        GlTexture first = this.colorTargets[0];

        return this.isWindow() ? this.device.getWindowHeight() : first == null ? 0 : first.getHeight();
    }

    /**
     * Returns a color target.
     *
     * @param index the color target, from {@code 0} below {@link GraphicsDevice#MAXIMUM_COLOR_TARGETS}
     * @return the texture, or {@code null} if none is set (always for the window)
     * @throws IndexOutOfBoundsException if the index is outside the color targets
     */
    @Override
    public @Nullable Texture getColorTarget(int index) {
        return this.colorTargets[requireIndex(index)];
    }

    /**
     * Sets a color target and attaches it to the framebuffer object. The color targets of one target have one size; a color target is an
     * uncompressed texture of the same device. A pass that draws into the target draws into the new color targets from its next draw or clear,
     * with its viewport and other state unchanged; the framebuffer of a running pass or canvas drawing stays bound.
     *
     * @param index   the color target, from {@code 0} below {@link GraphicsDevice#MAXIMUM_COLOR_TARGETS}
     * @param texture the texture, or {@code null} to write nothing there
     * @throws IndexOutOfBoundsException     if the index is outside the color targets
     * @throws IllegalArgumentException      if the texture is compressed, not an OpenGL texture or of another size than the other color targets
     * @throws UnsupportedOperationException if this is the window's target
     * @throws IllegalStateException         if the target is closed
     */
    @Override
    public void setColorTarget(int index, @Nullable Texture texture) {
        requireIndex(index);

        if (this.isWindow()) {
            throw Exceptions.newUnsupportedOperationException("The window target has no textures.");
        }

        this.requireOpen();

        GlTexture attached = null;

        if (texture != null) {
            if (!(texture instanceof GlTexture glTexture) || texture.getFormat().isCompressed()) {
                throw Exceptions.newIllegalArgumentException("The texture is no color target of the OpenGL device: {0}", texture);
            }

            for (GlTexture other : this.colorTargets) {
                if (other != null && other != this.colorTargets[index] &&
                    (other.getWidth() != texture.getWidth() || other.getHeight() != texture.getHeight())) {
                    throw Exceptions.newIllegalArgumentException("Color targets of one target have one size, not {0} by {1}.",
                                                                 texture.getWidth(), texture.getHeight());
                }
            }

            attached = glTexture;
        }

        this.device.flushCanvas();

        this.colorTargets[index] = attached;

        glBindFramebuffer(GL_FRAMEBUFFER, this.framebuffer);
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0 + index, GL_TEXTURE_2D, attached == null ? 0 : attached.getName(), 0);

        int drawBufferCount = 0;

        for (int slot = 0; slot < this.colorTargets.length; slot++) {
            if (this.colorTargets[slot] != null) {
                drawBufferCount = slot + 1;
            }
        }

        this.drawBuffers = new int[drawBufferCount];

        for (int slot = 0; slot < drawBufferCount; slot++) {
            this.drawBuffers[slot] = this.colorTargets[slot] != null ? GL_COLOR_ATTACHMENT0 + slot : GL_NONE;
        }

        this.device.restoreTargetBinding();
    }

    /**
     * Binds the framebuffer for drawing into every set color target.
     */
    void bind() {
        this.requireOpen();

        glBindFramebuffer(GL_FRAMEBUFFER, this.framebuffer);

        if (!this.isWindow()) {
            glDrawBuffers(this.drawBuffers);
        }
    }

    /**
     * Binds the framebuffer for drawing into color target {@code 0} only, as a canvas draws.
     */
    void bindFirst() {
        this.requireOpen();

        glBindFramebuffer(GL_FRAMEBUFFER, this.framebuffer);

        if (!this.isWindow()) {
            glDrawBuffer(GL_COLOR_ATTACHMENT0);
        }
    }

    /**
     * Selects a color target as the source of reads and copies of the bound framebuffer.
     *
     * @param index the color target, {@code 0} for the window
     * @throws IndexOutOfBoundsException if the color target is not set
     */
    void selectReadBuffer(int index) {
        if (this.isWindow()) {
            if (index != 0) {
                throw Exceptions.newIndexOutOfBoundsException("The window has only color target 0, not {0}.", index);
            }

            glReadBuffer(GL_BACK);

            return;
        }

        if (this.colorTargets[requireIndex(index)] == null) {
            throw Exceptions.newIndexOutOfBoundsException("Color target {0} is not set.", index);
        }

        glReadBuffer(GL_COLOR_ATTACHMENT0 + index);
    }


    /**
     * Reads a rectangle of a color target as {@link TextureFormat#RGBA8} pixels, for example for a screenshot. The read waits for the drawing
     * before it.
     *
     * @param index  the color target, {@code 0} for the window
     * @param x      the left pixel
     * @param y      the top pixel
     * @param width  the width in pixels
     * @param height the height in pixels
     * @param pixels the receiver of {@code width * height * 4} bytes, rows top first, from its position
     * @throws IllegalArgumentException  if the receiver has too little room
     * @throws IndexOutOfBoundsException if the rectangle is outside the target or the color target is not set
     * @throws IllegalStateException     if the target is closed
     */
    @Override
    public void readPixels(int index, int x, int y, int width, int height, @NotNull ByteBuffer pixels) {
        int rowBytes = width * RGBA_BYTES;
        int targetHeight = this.getHeight();

        if (pixels.remaining() < rowBytes * height) {
            throw Exceptions.newIllegalArgumentException("{0} by {1} pixels need {2} bytes, not {3}.", width, height,
                                                         rowBytes * height, pixels.remaining());
        }

        if (x < 0 || y < 0 || width < 0 || height < 0 || x + width > this.getWidth() || y + height > targetHeight) {
            throw Exceptions.newIndexOutOfBoundsException("The rectangle {0}, {1}, {2} by {3} is outside the target.", x, y, width, height);
        }

        ByteBuffer read = this.device.getStagingBytes(rowBytes * height);
        int position = pixels.position();

        this.device.flushCanvas();
        this.requireOpen();
        glBindFramebuffer(GL_FRAMEBUFFER, this.framebuffer);
        this.selectReadBuffer(index);
        glPixelStorei(GL_PACK_ALIGNMENT, 1);
        glReadPixels(x, targetHeight - y - height, width, height, GL_RGBA, GL_UNSIGNED_BYTE, read);

        this.device.restoreTargetBinding();

        for (int row = 0; row < height; row++) {
            pixels.put(position + row * rowBytes, read, (height - 1 - row) * rowBytes, rowBytes);
        }
    }

    private void requireOpen() {
        if (this.closed) {
            throw Exceptions.newIllegalStateException("The render target is closed.");
        }
    }

    private static int requireIndex(int index) {
        if (index < 0 || index >= GraphicsDevice.MAXIMUM_COLOR_TARGETS) {
            throw Exceptions.newIndexOutOfBoundsException("Color target {0} is outside {1}.", index, GraphicsDevice.MAXIMUM_COLOR_TARGETS);
        }

        return index;
    }


    /**
     * Disposes resources: deletes the framebuffer object; its textures stay. Closing the window's target does nothing. Closing again does
     * nothing.
     */
    @Override
    public void close() {
        if (this.closed || this.isWindow()) {
            return;
        }

        this.closed = true;

        glDeleteFramebuffers(this.framebuffer);
    }
}
