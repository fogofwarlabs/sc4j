package org.fogofwarlabs.sc4j.engine.client.render.image;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.render.GraphicsDevice;
import org.fogofwarlabs.sc4j.engine.client.render.RenderTarget;
import org.fogofwarlabs.sc4j.engine.client.render.Texture;
import org.fogofwarlabs.sc4j.engine.client.render.TextureFormat;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;

/**
 * Holds the color targets of a {@link RenderTarget} of an {@link ImageGraphicsDevice}: the device's window picture, or textures of the device.
 */
final class ImageRenderTarget implements RenderTarget {
    private static final int RGBA_BYTES = 4;
    private static final int GREEN_OFFSET = 1;
    private static final int BLUE_OFFSET = 2;
    private static final int ALPHA_OFFSET = 3;

    private static final int ARGB_ALPHA_SHIFT = 24;
    private static final int ARGB_RED_SHIFT = 16;
    private static final int ARGB_GREEN_SHIFT = 8;
    private static final int CHANNEL_MASK = 0xFF;

    /**
     * Checks a color target index.
     *
     * @param index the color target
     * @return the index
     * @throws IndexOutOfBoundsException if the index is outside {@link GraphicsDevice#MAXIMUM_COLOR_TARGETS}
     */
    static int requireColorTargetIndex(int index) {
        if (index < 0 || index >= GraphicsDevice.MAXIMUM_COLOR_TARGETS) {
            throw Exceptions.newIndexOutOfBoundsException("Color target {0} is outside {1}.", index, GraphicsDevice.MAXIMUM_COLOR_TARGETS);
        }

        return index;
    }


    private final @NotNull ImageGraphicsDevice device;
    private final boolean window;

    private final @Nullable ImageTexture @NotNull [] colorTargets;

    /**
     * Creates an {@link ImageRenderTarget} instance without color targets.
     *
     * @param device the device that created it
     * @param window whether it is the device's window target
     */
    ImageRenderTarget(@NotNull ImageGraphicsDevice device, boolean window) {
        this.device = device;
        this.window = window;

        this.colorTargets = new ImageTexture[GraphicsDevice.MAXIMUM_COLOR_TARGETS];
    }

    /**
     * @return the device that created the target
     */
    @NotNull ImageGraphicsDevice getDevice() {
        return this.device;
    }

    /**
     * @return {@code true} if this is the window's target, {@code false} if it draws into textures
     */
    @Override
    public boolean isWindow() {
        return this.window;
    }

    /**
     * @return the width in pixels: the window's framebuffer width, or the width of color target {@code 0} ({@code 0} without one)
     */
    @Override
    public int getWidth() {
        ImageTexture first = this.colorTargets[0];

        return this.window ? this.device.getWindowImage().getWidth() : first == null ? 0 : first.getWidth();
    }

    /**
     * @return the height in pixels: the window's framebuffer height, or the height of color target {@code 0} ({@code 0} without one)
     */
    @Override
    public int getHeight() {
        ImageTexture first = this.colorTargets[0];

        return this.window ? this.device.getWindowImage().getHeight() : first == null ? 0 : first.getHeight();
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
        return this.colorTargets[requireColorTargetIndex(index)];
    }

    /**
     * Sets a color target. The color targets of one target have one size; a color target is an uncompressed texture of the same device. A pass
     * that draws into the target draws into the new color targets from its next draw or clear, with its viewport and other state unchanged.
     *
     * @param index   the color target, from {@code 0} below {@link GraphicsDevice#MAXIMUM_COLOR_TARGETS}
     * @param texture the texture, or {@code null} to write nothing there
     * @throws IndexOutOfBoundsException     if the index is outside the color targets
     * @throws IllegalArgumentException      if the texture is compressed or of another device
     * @throws UnsupportedOperationException if this is the window's target
     */
    @Override
    public void setColorTarget(int index, @Nullable Texture texture) {
        requireColorTargetIndex(index);

        if (this.window) {
            throw Exceptions.newUnsupportedOperationException("The window target has no textures.");
        }

        if (texture == null) {
            this.colorTargets[index] = null;

            return;
        }

        if (!(texture instanceof ImageTexture imageTexture) || imageTexture.getDevice() != this.device || texture.getFormat().isCompressed()) {
            throw Exceptions.newIllegalArgumentException("The texture is no color target of this device: {0}", texture);
        }

        this.colorTargets[index] = imageTexture;
    }

    /**
     * Returns the picture of a color target.
     *
     * @param index the color target, {@code 0} for the window
     * @return the window picture or the texture's picture
     * @throws IndexOutOfBoundsException if the index is outside the color targets or the color target is not set
     */
    @NotNull BufferedImage getImage(int index) {
        if (this.window) {
            if (index != 0) {
                throw Exceptions.newIndexOutOfBoundsException("The window has only color target 0, not {0}.", index);
            }

            return this.device.getWindowImage();
        }

        ImageTexture texture = this.colorTargets[requireColorTargetIndex(index)];

        if (texture == null) {
            throw Exceptions.newIndexOutOfBoundsException("Color target {0} is not set.", index);
        }

        return texture.getImage();
    }

    /**
     * Drops the kept copies of a color target's texture after its picture changed.
     *
     * @param index the color target
     */
    void invalidate(int index) {
        ImageTexture texture = this.window ? null : this.colorTargets[index];

        if (texture != null) {
            texture.invalidate();
        }
    }


    /**
     * Reads a rectangle of a color target as {@link TextureFormat#RGBA8} pixels, for example for a screenshot.
     *
     * @param index  the color target, {@code 0} for the window
     * @param x      the left pixel
     * @param y      the top pixel
     * @param width  the width in pixels
     * @param height the height in pixels
     * @param pixels the receiver of {@code width * height * 4} bytes, rows top first, from its position
     * @throws IllegalArgumentException  if the receiver has too little room
     * @throws IndexOutOfBoundsException if the rectangle is outside the target or the color target is not set
     */
    @Override
    public void readPixels(int index, int x, int y, int width, int height, @NotNull ByteBuffer pixels) {
        BufferedImage image = this.getImage(index);

        if (pixels.remaining() < width * height * RGBA_BYTES) {
            throw Exceptions.newIllegalArgumentException("{0} by {1} pixels need {2} bytes, not {3}.", width, height, width * height * RGBA_BYTES,
                                                         pixels.remaining());
        }

        int[] argb = image.getRGB(x, y, width, height, null, 0, width);
        int position = pixels.position();

        for (int pixelIndex = 0; pixelIndex < argb.length; pixelIndex++) {
            int pixel = argb[pixelIndex];
            int offset = position + pixelIndex * RGBA_BYTES;

            pixels.put(offset, (byte) (pixel >>> ARGB_RED_SHIFT));
            pixels.put(offset + GREEN_OFFSET, (byte) (pixel >>> ARGB_GREEN_SHIFT));
            pixels.put(offset + BLUE_OFFSET, (byte) pixel);
            pixels.put(offset + ALPHA_OFFSET, (byte) (pixel >>> ARGB_ALPHA_SHIFT & CHANNEL_MASK));
        }
    }


    /**
     * Disposes resources: releases the target; its textures stay. A software target holds nothing else. Closing again does nothing.
     */
    @Override
    public void close() {
    }
}
