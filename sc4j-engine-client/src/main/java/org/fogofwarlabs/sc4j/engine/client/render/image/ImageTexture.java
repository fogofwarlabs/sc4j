package org.fogofwarlabs.sc4j.engine.client.render.image;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.render.*;
import org.fogofwarlabs.sc4j.engine.resource.graphics.Channel;
import org.fogofwarlabs.sc4j.engine.resource.graphics.Swizzle;
import org.fogofwarlabs.sc4j.engine.resource.texel.TexelFormat;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.awt.image.BufferedImage;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.util.HashMap;
import java.util.Map;

/**
 * Holds a {@link Texture} of an {@link ImageGraphicsDevice} as a Java2D picture of level {@code 0}. Stored {@link TexelFormat#RGBA8},
 * {@link TexelFormat#RG8} and {@link TexelFormat#R8} texels are kept as ARGB pixels ({@code R8} as gray, {@code RG8} with no blue); writes of
 * other levels are checked and not kept. A swizzle other than the identity is applied when the picture is drawn, to the channels a sampler reads
 * ({@code R8} as red, {@code RG8} as red and green, the missing channels {@code 0} and alpha {@code 1}). Tinted copies, swizzled copies and the
 * distance field coverage are made once and kept until the texels change.
 */
final class ImageTexture implements Texture {
    private static final int OPAQUE_WHITE = 0xFFFFFFFF;
    private static final int OPAQUE_ALPHA = 0xFF000000;
    private static final int TRANSPARENT = 0;

    private static final int RGBA_RED_SHIFT = 24;
    private static final int RGBA_GREEN_SHIFT = 16;
    private static final int RGBA_BLUE_SHIFT = 8;

    private static final int ARGB_ALPHA_SHIFT = 24;
    private static final int ARGB_RED_SHIFT = 16;
    private static final int ARGB_GREEN_SHIFT = 8;

    private static final int CHANNEL_MASK = 0xFF;
    private static final int HALF_DIVISOR = 2;

    private static final int GREEN_OFFSET = 1;
    private static final int BLUE_OFFSET = 2;
    private static final int ALPHA_OFFSET = 3;
    private static final int RGBA_BYTES = 4;

    private static int multiply(int value, int factor) {
        return (value * factor + CHANNEL_MASK / HALF_DIVISOR) / CHANNEL_MASK;
    }

    /**
     * Multiplies a picture with a colour channel by channel, alpha included.
     *
     * @param image the picture, packed {@code 0xAARRGGBB}
     * @param color the packed {@code 0xRRGGBBAA} colour
     * @return the created tinted copy
     */
    static @NotNull BufferedImage tint(@NotNull BufferedImage image, int color) {
        int width = image.getWidth();
        int height = image.getHeight();
        int[] pixels = image.getRGB(0, 0, width, height, null, 0, width);
        int red = color >>> RGBA_RED_SHIFT;
        int green = color >>> RGBA_GREEN_SHIFT & CHANNEL_MASK;
        int blue = color >>> RGBA_BLUE_SHIFT & CHANNEL_MASK;
        int alpha = color & CHANNEL_MASK;
        BufferedImage copy = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);

        for (int index = 0; index < pixels.length; index++) {
            int pixel = pixels[index];

            pixels[index] = multiply(pixel >>> ARGB_ALPHA_SHIFT, alpha) << ARGB_ALPHA_SHIFT |
                            multiply(pixel >>> ARGB_RED_SHIFT & CHANNEL_MASK, red) << ARGB_RED_SHIFT |
                            multiply(pixel >>> ARGB_GREEN_SHIFT & CHANNEL_MASK, green) << ARGB_GREEN_SHIFT |
                            multiply(pixel & CHANNEL_MASK, blue);
        }

        copy.setRGB(0, 0, width, height, pixels, 0, width);

        return copy;
    }

    private static @NotNull BufferedImage swizzle(@NotNull BufferedImage image, @NotNull TexelFormat format, @NotNull Swizzle swizzle) {
        int width = image.getWidth();
        int height = image.getHeight();
        int[] pixels = image.getRGB(0, 0, width, height, null, 0, width);
        BufferedImage copy = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Channel red = swizzle.getSource(Channel.RED);
        Channel green = swizzle.getSource(Channel.GREEN);
        Channel blue = swizzle.getSource(Channel.BLUE);
        Channel alpha = swizzle.getSource(Channel.ALPHA);

        for (int index = 0; index < pixels.length; index++) {
            int sampled = toSampled(pixels[index], format);

            pixels[index] = readChannel(sampled, alpha) << ARGB_ALPHA_SHIFT | readChannel(sampled, red) << ARGB_RED_SHIFT |
                            readChannel(sampled, green) << ARGB_GREEN_SHIFT | readChannel(sampled, blue);
        }

        copy.setRGB(0, 0, width, height, pixels, 0, width);

        return copy;
    }

    /**
     * Returns the channels a sampler reads from a kept pixel: {@code R8} as red, {@code RG8} as red and green, the missing colour channels
     * {@code 0} and alpha {@code 1}.
     *
     * @param pixel  the kept ARGB pixel
     * @param format the stored format
     * @return the sampled ARGB pixel
     */
    private static int toSampled(int pixel, @NotNull TexelFormat format) {
        return switch (format) {
            case RGBA8 -> pixel;
            case RG8 -> OPAQUE_ALPHA | pixel & (CHANNEL_MASK << ARGB_RED_SHIFT | CHANNEL_MASK << ARGB_GREEN_SHIFT);
            default -> OPAQUE_ALPHA | pixel & CHANNEL_MASK << ARGB_RED_SHIFT;
        };
    }

    private static int readChannel(int sampled, @NotNull Channel channel) {
        return switch (channel) {
            case RED -> sampled >>> ARGB_RED_SHIFT & CHANNEL_MASK;
            case GREEN -> sampled >>> ARGB_GREEN_SHIFT & CHANNEL_MASK;
            case BLUE -> sampled & CHANNEL_MASK;
            case ALPHA -> sampled >>> ARGB_ALPHA_SHIFT;
            case ZERO -> 0;
            case ONE -> CHANNEL_MASK;
        };
    }


    private final @NotNull ImageGraphicsDevice device;
    private final @NotNull TextureLayout layout;
    private final @NotNull BufferedImage image;

    private final @NotNull Map<@NotNull Integer, @NotNull BufferedImage> tinted;
    private final @NotNull Map<@NotNull Integer, @NotNull BufferedImage> coverageTinted;

    private @NotNull TextureSampling sampling;
    private @Nullable BufferedImage swizzled;

    private boolean closed;

    /**
     * Creates an {@link ImageTexture} instance with transparent texels.
     *
     * @param device   the device that created it
     * @param layout   the layout, of a stored format the device takes natively
     * @param sampling the sampling
     */
    ImageTexture(@NotNull ImageGraphicsDevice device, @NotNull TextureLayout layout, @NotNull TextureSampling sampling) {
        this.device = device;
        this.layout = layout;
        this.image  = new BufferedImage(layout.getSpec().getWidth(), layout.getSpec().getHeight(), BufferedImage.TYPE_INT_ARGB);

        this.tinted         = new HashMap<>();
        this.coverageTinted = new HashMap<>();

        this.sampling = sampling;
        this.swizzled = null;

        this.closed = false;
    }

    /**
     * @return the device that created the texture
     */
    @NotNull ImageGraphicsDevice getDevice() {
        return this.device;
    }

    /**
     * @return the format the texel data comes in; a texture or texture array may store it converted ({@link TextureLayout#getStoredFormat})
     */
    @Override
    public @NotNull TexelFormat getFormat() {
        return this.layout.getRequestedFormat();
    }

    /**
     * @return the width of level {@code 0} in texels
     */
    @Override
    public int getWidth() {
        return this.image.getWidth();
    }

    /**
     * @return the height of level {@code 0} in texels
     */
    @Override
    public int getHeight() {
        return this.image.getHeight();
    }

    /**
     * @return how the device stores the texels
     */
    @Override
    public @NotNull TextureLayout getLayout() {
        return this.layout;
    }

    /**
     * @return the sampling of the texture
     */
    @Override
    public @NotNull TextureSampling getSampling() {
        return this.sampling;
    }

    /**
     * Sets how the texture is sampled.
     * <p>
     * A picture is always drawn nearest-neighbour.
     *
     * @param sampling the sampling
     * @throws IllegalStateException if the texture is closed
     */
    @Override
    public void setSampling(@NotNull TextureSampling sampling) {
        this.requireOpen();

        this.sampling = sampling;
    }

    /**
     * Returns the picture drawn into as a colour target; the caller calls {@link #invalidate()} after drawing.
     *
     * @return the picture
     */
    @NotNull BufferedImage getImage() {
        return this.image;
    }

    /**
     * Returns the picture as a sampler reads it, with the swizzle applied, multiplied with a colour channel by channel, alpha included.
     *
     * @param color the packed {@code 0xRRGGBBAA} colour
     * @return the sampled picture for opaque white, the kept tinted copy otherwise
     */
    @NotNull BufferedImage getImage(int color) {
        BufferedImage sampled = this.getSampledImage();

        if (color == OPAQUE_WHITE) {
            return sampled;
        }

        return this.tinted.computeIfAbsent(color, key -> tint(sampled, key));
    }

    /**
     * Returns the picture as a sampler reads it.
     *
     * @return the picture itself for the identity swizzle, the kept swizzled copy otherwise
     */
    private @NotNull BufferedImage getSampledImage() {
        Swizzle swizzle = this.layout.getSpec().getSwizzle();

        if (swizzle.equals(Swizzle.IDENTITY)) {
            return this.image;
        }

        BufferedImage current = this.swizzled;

        if (current == null) {
            current       = swizzle(this.image, this.layout.getStoredFormat(), swizzle);
            this.swizzled = current;
        }

        return current;
    }

    /**
     * Returns the distance field coverage multiplied with a colour: texels whose red channel reaches {@link Canvas#DISTANCE_FIELD_EDGE} are
     * the colour, the others transparent.
     *
     * @param color the packed {@code 0xRRGGBBAA} colour
     * @return the kept coverage picture of the colour
     */
    @NotNull BufferedImage getCoverage(int color) {
        return this.coverageTinted.computeIfAbsent(color, key -> {
            int width = this.image.getWidth();
            int height = this.image.getHeight();
            int[] pixels = this.image.getRGB(0, 0, width, height, null, 0, width);
            BufferedImage coverage = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);

            for (int index = 0; index < pixels.length; index++) {
                pixels[index] = (pixels[index] >>> ARGB_RED_SHIFT & CHANNEL_MASK) >= Canvas.DISTANCE_FIELD_EDGE ? OPAQUE_WHITE : TRANSPARENT;
            }

            coverage.setRGB(0, 0, width, height, pixels, 0, width);

            return tint(coverage, key);
        });
    }

    /**
     * Drops the tinted, swizzled and coverage copies after the texels changed.
     */
    void invalidate() {
        this.swizzled = null;
        this.tinted.clear();
        this.coverageTinted.clear();
    }


    /**
     * Replaces a rectangle of texels of one level with texels in the stored format ({@link TextureLayout#getStoredFormat}). A compressed format
     * takes whole blocks: the rectangle starts on a block boundary and ends on one or at the level's edge.
     * <p>
     * Writes of levels above {@code 0} are checked and not kept.
     *
     * @param level  the level, from {@code 0} below the spec's level count
     * @param x      the left texel
     * @param y      the top texel
     * @param width  the width in texels
     * @param height the height in texels
     * @param texels the texels in the stored format ({@link TexelFormat#getDataSize}), from the segment's start
     * @throws IllegalArgumentException  if the segment holds fewer bytes than the rectangle needs
     * @throws IndexOutOfBoundsException if the level is outside the levels or the rectangle is not inside the level
     * @throws IllegalStateException     if the texture is closed
     */
    @Override
    public void writeLevel(int level, int x, int y, int width, int height, @NotNull MemorySegment texels) {
        this.requireOpen();

        TextureSpec spec = this.layout.getSpec();
        int levelWidth = spec.getLevelWidth(level);
        int levelHeight = spec.getLevelHeight(level);

        if (x < 0 || y < 0 || width < 0 || height < 0 || x + width > levelWidth || y + height > levelHeight) {
            throw Exceptions.newIndexOutOfBoundsException("The rectangle {0}, {1}, {2} by {3} is outside level {4}.", x, y, width, height, level);
        }

        TexelFormat format = this.layout.getStoredFormat();
        long size = format.getDataSize(width, height);

        if (texels.byteSize() < size) {
            throw Exceptions.newIllegalArgumentException("{0} texels of {1} by {2} need {3} bytes, not {4}.", format, width, height, size,
                                                         texels.byteSize());
        }

        if (level != 0 || width == 0 || height == 0) {
            return;
        }

        int[] pixels = new int[width * height];
        int unitBytes = format.getUnitBytes();

        for (int index = 0; index < pixels.length; index++) {
            long offset = (long) index * unitBytes;
            int red = texels.get(ValueLayout.JAVA_BYTE, offset) & CHANNEL_MASK;

            pixels[index] = switch (format) {
                case RGBA8 -> (texels.get(ValueLayout.JAVA_BYTE, offset + ALPHA_OFFSET) & CHANNEL_MASK) << ARGB_ALPHA_SHIFT |
                              red << ARGB_RED_SHIFT |
                              (texels.get(ValueLayout.JAVA_BYTE, offset + GREEN_OFFSET) & CHANNEL_MASK) << ARGB_GREEN_SHIFT |
                              texels.get(ValueLayout.JAVA_BYTE, offset + BLUE_OFFSET) & CHANNEL_MASK;
                case RG8 -> OPAQUE_ALPHA | red << ARGB_RED_SHIFT |
                            (texels.get(ValueLayout.JAVA_BYTE, offset + GREEN_OFFSET) & CHANNEL_MASK) << ARGB_GREEN_SHIFT;
                default -> OPAQUE_ALPHA | red << ARGB_RED_SHIFT | red << ARGB_GREEN_SHIFT | red;
            };
        }

        this.image.setRGB(x, y, width, height, pixels, 0, width);
        this.invalidate();
    }

    /**
     * Replaces rows of level {@code 0} of an {@link TexelFormat#RGBA8} texture from packed {@code 0xAARRGGBB} pixels of the whole level with
     * straight alpha.
     *
     * @param top    the first row to replace
     * @param bottom the last row to replace; nothing is replaced when it is above the first
     * @param argb   the whole level's row-major pixels, top row first
     * @throws IllegalArgumentException if the texture is not {@link TexelFormat#RGBA8} or the pixels do not cover the rows
     * @throws IllegalStateException    if the texture is closed
     */
    @Override
    public void writeArgbRows(int top, int bottom, int @NotNull [] argb) {
        this.requireOpen();

        int width = this.image.getWidth();
        int rows = bottom - top + 1;

        if (this.getFormat() != TexelFormat.RGBA8) {
            throw Exceptions.newIllegalArgumentException("Packed pixels fill RGBA8 textures, not {0}.", this.getFormat());
        }

        if (rows <= 0) {
            return;
        }

        if (top < 0 || bottom >= this.image.getHeight() || argb.length < (bottom + 1) * width) {
            throw Exceptions.newIllegalArgumentException("The pixels do not cover rows {0} to {1}.", top, bottom);
        }

        this.image.setRGB(0, top, width, rows, argb, top * width, width);
        this.invalidate();
    }

    private void requireOpen() {
        if (this.closed) {
            throw Exceptions.newIllegalStateException("The texture is closed.");
        }
    }


    /**
     * Disposes resources: drops the tinted, swizzled, masked and coverage copies and stops counting the texels in the device's memory; a Java2D
     * picture needs no release. Closing again does nothing.
     */
    @Override
    public void close() {
        if (this.closed) {
            return;
        }

        this.closed = true;
        this.invalidate();
        this.device.releaseTexture(this.layout);
    }
}
