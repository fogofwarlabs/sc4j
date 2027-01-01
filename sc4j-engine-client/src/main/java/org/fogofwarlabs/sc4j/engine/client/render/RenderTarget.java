package org.fogofwarlabs.sc4j.engine.client.render;

import org.fogofwarlabs.sc4j.engine.resource.texel.TexelFormat;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.ByteBuffer;

/**
 * Holds what a {@link RenderPass} or a {@link Canvas} draws into: the window ({@link GraphicsDevice#getWindowTarget}) or up to
 * {@link GraphicsDevice#MAXIMUM_COLOR_TARGETS} textures of the device as colour targets ({@link GraphicsDevice#createRenderTarget}), which the
 * fragment outputs of a shader write in order of their index. Colour targets may change between passes and during a pass into the target.
 * <p>
 * Pixel rectangles of a target (viewports, scissors, reads and copies) count rows from the top of the target as it is shown.
 */
public interface RenderTarget extends AutoCloseable {
    /**
     * @return {@code true} if this is the window's target, {@code false} if it draws into textures
     */
    boolean isWindow();

    /**
     * @return the width in pixels: the window's framebuffer width, or the width of colour target {@code 0} ({@code 0} without one)
     */
    int getWidth();

    /**
     * @return the height in pixels: the window's framebuffer height, or the height of colour target {@code 0} ({@code 0} without one)
     */
    int getHeight();

    /**
     * Returns a colour target.
     *
     * @param index the colour target, from {@code 0} below {@link GraphicsDevice#MAXIMUM_COLOR_TARGETS}
     * @return the texture, or {@code null} if none is set (always for the window)
     * @throws IndexOutOfBoundsException if the index is outside the colour targets
     */
    @Nullable Texture findColorTarget(int index);

    /**
     * Sets a colour target. The colour targets of one target have one size; a colour target is an uncompressed texture of the same device. A pass
     * that draws into the target draws into the new colour targets from its next draw or clear, with its viewport and other state unchanged.
     *
     * @param index   the colour target, from {@code 0} below {@link GraphicsDevice#MAXIMUM_COLOR_TARGETS}
     * @param texture the texture, or {@code null} to write nothing there
     * @throws IndexOutOfBoundsException     if the index is outside the colour targets
     * @throws IllegalArgumentException      if the texture is compressed, of another device or of another size than the other colour targets
     * @throws UnsupportedOperationException if this is the window's target
     * @throws IllegalStateException         if the target is closed
     */
    void setColorTarget(int index, @Nullable Texture texture);


    /**
     * Reads a rectangle of a colour target as {@link TexelFormat#RGBA8} pixels. The read waits for the drawing before it.
     *
     * @param index  the colour target, {@code 0} for the window
     * @param x      the left pixel
     * @param y      the top pixel
     * @param width  the width in pixels
     * @param height the height in pixels
     * @param pixels the receiver of {@code width * height * 4} bytes, rows top first, from its position
     * @throws IllegalArgumentException  if the receiver has too little room
     * @throws IndexOutOfBoundsException if the rectangle is outside the target or the colour target is not set
     * @throws IllegalStateException     if the target is closed
     */
    void readPixels(int index, int x, int y, int width, int height, @NotNull ByteBuffer pixels);


    /**
     * Disposes resources: releases the target; its textures stay. Closing the window's target does nothing. Closing again does nothing.
     */
    @Override
    void close();
}
