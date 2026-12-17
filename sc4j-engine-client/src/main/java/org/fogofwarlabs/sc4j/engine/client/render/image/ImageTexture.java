package org.fogofwarlabs.sc4j.engine.client.render.image;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.render.Texture;
import org.fogofwarlabs.sc4j.engine.client.render.TextureFormat;
import org.fogofwarlabs.sc4j.engine.client.render.TextureSampling;
import org.jetbrains.annotations.NotNull;

import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;

/**
 * Holds a {@link Texture} of an {@link ImageGraphicsDevice} as a Java2D picture. {@link TextureFormat#RGBA8}, {@link TextureFormat#RG8} and
 * {@link TextureFormat#R8} texels are kept as ARGB pixels ({@code R8} as gray, {@code RG8} with no blue). Tinted copies, team colour masked
 * copies and the distance field coverage are made once and kept until the texels change.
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

    private static final long TINT_MASK = 0xFFFFFFFFL;

    /**
     * Holds the masked copies of a texture made with one mask, per team colour and tint, and the revision of the mask's texels they were made
     * from.
     */
    private static final class MaskedImages {
        private final @NotNull Map<@NotNull Long, @NotNull BufferedImage> images;

        private int maskRevision;

        private MaskedImages(int maskRevision) {
            this.images = new HashMap<>();

            this.maskRevision = maskRevision;
        }
    }

    private static int multiply(int value, int factor) {
        return (value * factor + CHANNEL_MASK / HALF_DIVISOR) / CHANNEL_MASK;
    }

    private static int toArgb(int rgba) {
        return (rgba & CHANNEL_MASK) << ARGB_ALPHA_SHIFT | rgba >>> RGBA_BLUE_SHIFT;
    }

    private static @NotNull BufferedImage tint(@NotNull BufferedImage image, int color) {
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

    private static @NotNull BufferedImage addTeamColor(@NotNull BufferedImage image, @NotNull BufferedImage mask, int teamColor) {
        int width = image.getWidth();
        int height = image.getHeight();
        int maskWidth = mask.getWidth();
        int maskHeight = mask.getHeight();
        int[] pixels = image.getRGB(0, 0, width, height, null, 0, width);
        int[] weights = mask.getRGB(0, 0, maskWidth, maskHeight, null, 0, maskWidth);
        int teamRed = teamColor >>> ARGB_RED_SHIFT & CHANNEL_MASK;
        int teamGreen = teamColor >>> ARGB_GREEN_SHIFT & CHANNEL_MASK;
        int teamBlue = teamColor & CHANNEL_MASK;
        BufferedImage copy = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);

        for (int row = 0; row < height; row++) {
            int maskRow = row * maskHeight / height;

            for (int column = 0; column < width; column++) {
                int index = row * width + column;
                int pixel = pixels[index];
                int weight = weights[maskRow * maskWidth + column * maskWidth / width] >>> ARGB_RED_SHIFT & CHANNEL_MASK;

                pixels[index] = pixel & OPAQUE_ALPHA |
                                addChannel(pixel >>> ARGB_RED_SHIFT & CHANNEL_MASK, teamRed, weight) << ARGB_RED_SHIFT |
                                addChannel(pixel >>> ARGB_GREEN_SHIFT & CHANNEL_MASK, teamGreen, weight) << ARGB_GREEN_SHIFT |
                                addChannel(pixel & CHANNEL_MASK, teamBlue, weight);
            }
        }

        copy.setRGB(0, 0, width, height, pixels, 0, width);

        return copy;
    }

    private static int addChannel(int value, int team, int weight) {
        return Math.min(CHANNEL_MASK, value + multiply(team, weight));
    }


    private final @NotNull ImageGraphicsDevice device;
    private final @NotNull TextureFormat format;
    private final @NotNull BufferedImage image;

    private final @NotNull Map<@NotNull Integer, @NotNull BufferedImage> tinted;
    private final @NotNull Map<@NotNull Integer, @NotNull BufferedImage> coverageTinted;
    private final @NotNull Map<@NotNull ImageTexture, @NotNull MaskedImages> masked;

    private @NotNull TextureSampling sampling;

    private int revision;
    private boolean closed;

    /**
     * Creates an {@link ImageTexture} instance with transparent texels.
     *
     * @param device   the device that created it
     * @param width    the width in texels
     * @param height   the height in texels
     * @param format   the texel format
     * @param sampling the sampling
     */
    ImageTexture(@NotNull ImageGraphicsDevice device, int width, int height, @NotNull TextureFormat format, @NotNull TextureSampling sampling) {
        this.device = device;
        this.format = format;
        this.image  = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);

        this.tinted         = new HashMap<>();
        this.coverageTinted = new HashMap<>();
        this.masked         = new IdentityHashMap<>();

        this.sampling = sampling;

        this.revision = 0;
        this.closed   = false;
    }

    /**
     * @return the device that created the texture
     */
    @NotNull ImageGraphicsDevice getDevice() {
        return this.device;
    }

    /**
     * @return the texel layout
     */
    @Override
    public @NotNull TextureFormat getFormat() {
        return this.format;
    }

    /**
     * @return the width in texels
     */
    @Override
    public int getWidth() {
        return this.image.getWidth();
    }

    /**
     * @return the height in texels
     */
    @Override
    public int getHeight() {
        return this.image.getHeight();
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
     * Returns the picture multiplied with a colour channel by channel, alpha included.
     *
     * @param color the packed {@code 0xRRGGBBAA} colour
     * @return the picture itself for opaque white, the kept tinted copy otherwise
     */
    @NotNull BufferedImage getImage(int color) {
        if (color == OPAQUE_WHITE) {
            return this.image;
        }

        return this.tinted.computeIfAbsent(color, key -> tint(this.image, key));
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
     * Returns the picture with a team colour added through a mask, multiplied with a colour channel by channel: the colour channels are
     * {@code min(rgb + mask.red * team, 1)}, the alpha is the picture's; the mask is sampled at the same texture coordinates.
     *
     * @param mask      the mask texture of the same device, its red channel the weight of the team colour
     * @param teamColor the team colour, packed {@code 0xRRGGBB}
     * @param color     the packed {@code 0xRRGGBBAA} colour
     * @return the kept masked copy of the mask, team colour and colour
     */
    @NotNull BufferedImage getMaskedImage(@NotNull ImageTexture mask, int teamColor, int color) {
        MaskedImages images = this.masked.get(mask);

        if (images == null) {
            images = new MaskedImages(mask.revision);
            this.masked.put(mask, images);
        } else if (images.maskRevision != mask.revision) {
            images.images.clear();
            images.maskRevision = mask.revision;
        }

        long key = (long) teamColor << Integer.SIZE | color & TINT_MASK;
        BufferedImage maskedImage = images.images.get(key);

        if (maskedImage == null) {
            BufferedImage added = addTeamColor(this.image, mask.image, teamColor);

            maskedImage = color == OPAQUE_WHITE ? added : tint(added, color);
            images.images.put(key, maskedImage);
        }

        return maskedImage;
    }

    /**
     * Drops the tinted, masked and coverage copies after the texels changed.
     */
    void invalidate() {
        this.tinted.clear();
        this.coverageTinted.clear();
        this.masked.clear();
        this.revision++;
    }


    /**
     * Replaces a rectangle of texels.
     *
     * @param x      the left texel
     * @param y      the top texel
     * @param width  the width in texels
     * @param height the height in texels
     * @param texels the texels in the texture's format, from the buffer's position
     * @throws IllegalArgumentException  if the buffer holds fewer bytes than the rectangle needs
     * @throws IndexOutOfBoundsException if the rectangle is not inside the texture
     * @throws IllegalStateException     if the texture is closed
     */
    @Override
    public void write(int x, int y, int width, int height, @NotNull ByteBuffer texels) {
        this.requireOpen();
        this.requireInside(x, y, width, height);

        int size = this.format.getDataSize(width, height);

        if (texels.remaining() < size) {
            throw Exceptions.newIllegalArgumentException("{0} texels of {1} by {2} need {3} bytes, not {4}.", this.format, width, height, size,
                                                         texels.remaining());
        }

        int[] pixels = new int[width * height];
        int position = texels.position();
        int unitBytes = this.format.getUnitBytes();

        for (int index = 0; index < pixels.length; index++) {
            int offset = position + index * unitBytes;
            int red = texels.get(offset) & CHANNEL_MASK;

            pixels[index] = switch (this.format) {
                case RGBA8 -> (texels.get(offset + ALPHA_OFFSET) & CHANNEL_MASK) << ARGB_ALPHA_SHIFT |
                              red << ARGB_RED_SHIFT |
                              (texels.get(offset + GREEN_OFFSET) & CHANNEL_MASK) << ARGB_GREEN_SHIFT |
                              texels.get(offset + BLUE_OFFSET) & CHANNEL_MASK;
                case RG8 -> OPAQUE_ALPHA | red << ARGB_RED_SHIFT | (texels.get(offset + GREEN_OFFSET) & CHANNEL_MASK) << ARGB_GREEN_SHIFT;
                default -> OPAQUE_ALPHA | red << ARGB_RED_SHIFT | red << ARGB_GREEN_SHIFT | red;
            };
        }

        this.image.setRGB(x, y, width, height, pixels, 0, width);
        this.invalidate();
    }

    /**
     * Replaces rows of an {@link TextureFormat#RGBA8} texture from packed {@code 0xRRGGBBAA} ints of the whole texture.
     *
     * @param top    the first row to replace
     * @param bottom the last row to replace; nothing is replaced when it is above the first
     * @param pixels the whole texture's row-major texels, top row first
     * @throws IllegalArgumentException if the texture is not {@link TextureFormat#RGBA8} or the pixels do not cover the rows
     * @throws IllegalStateException    if the texture is closed
     */
    @Override
    public void writeRows(int top, int bottom, int @NotNull [] pixels) {
        this.requireOpen();

        int width = this.image.getWidth();
        int rows = bottom - top + 1;

        if (this.format != TextureFormat.RGBA8) {
            throw Exceptions.newIllegalArgumentException("Packed pixels fill RGBA8 textures, not {0}.", this.format);
        }

        if (rows <= 0) {
            return;
        }

        if (top < 0 || bottom >= this.image.getHeight() || pixels.length < (bottom + 1) * width) {
            throw Exceptions.newIllegalArgumentException("The texels do not cover rows {0} to {1}.", top, bottom);
        }

        int[] argb = new int[width * rows];

        for (int index = 0; index < argb.length; index++) {
            argb[index] = toArgb(pixels[top * width + index]);
        }

        this.image.setRGB(0, top, width, rows, argb, 0, width);
        this.invalidate();
    }

    /**
     * Replaces the texels from packed {@code 0xAARRGGBB} pixels, as {@link Canvas#uploadTexture} takes them.
     *
     * @param colors the row-major pixels, top row first
     */
    void writeArgb(int @NotNull [] colors) {
        this.image.setRGB(0, 0, this.image.getWidth(), this.image.getHeight(), colors, 0, this.image.getWidth());
        this.invalidate();
    }

    private void requireInside(int x, int y, int width, int height) {
        if (x < 0 || y < 0 || width < 0 || height < 0 || x + width > this.image.getWidth() || y + height > this.image.getHeight()) {
            throw Exceptions.newIndexOutOfBoundsException("The rectangle {0}, {1}, {2} by {3} is outside the texture.", x, y, width, height);
        }
    }

    private void requireOpen() {
        if (this.closed) {
            throw Exceptions.newIllegalStateException("The texture is closed.");
        }
    }


    /**
     * Disposes resources: drops the tinted, masked and coverage copies; a Java2D picture needs no release. Closing again does nothing.
     */
    @Override
    public void close() {
        this.closed = true;
        this.invalidate();
    }
}
