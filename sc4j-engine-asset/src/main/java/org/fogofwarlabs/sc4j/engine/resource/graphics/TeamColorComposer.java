package org.fogofwarlabs.sc4j.engine.resource.graphics;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Composes sprite frames in a team colour on the CPU, without a graphics device: the colour layer ({@link LayerRoles#COLOR}) with the team
 * colour mixed in by the team colour mask ({@link LayerRoles#TEAM_MASK}), {@code rgb = mix(rgb, team, mask / 255)} with a straight mask
 * read from the mask's red channel after its swizzle. A fully transparent pixel composes to {@code 0}.
 * <p>
 * A frame composes at the colour layer's resolution: its atlas rectangle times {@code colorWidth / atlasWidth}, which must be whole texels.
 * A mask of another resolution is sampled at the nearest texel. Palette indices compose only with a palette, so a colour layer of
 * {@link PixelFormat#INDEXED_8} is refused.
 */
public final class TeamColorComposer {
    private static final int ALPHA_SHIFT = 24;
    private static final int RED_SHIFT = 16;
    private static final int GREEN_SHIFT = 8;
    private static final int BLUE_SHIFT = 0;
    private static final int TEAM_RGB_SHIFT = 8;

    private static final int CHANNEL_MASK = 0xFF;
    private static final int RGB_MASK = 0xFFFFFF;

    private static final int HALF = 2;

    /**
     * Mixes a team colour into the colour channels of a pixel.
     *
     * @param color   the pixel, packed {@code 0xAARRGGBB} or {@code 0xRRGGBB}; its alpha is ignored
     * @param teamRgb the team colour, packed {@code 0xRRGGBB}
     * @param mask    the mask value, {@code 0} (the pixel's colour) up to {@code 255} (the team colour)
     * @return the mixed colour, packed {@code 0xRRGGBB}
     */
    public static int mix(int color, int teamRgb, int mask) {
        if (mask == 0) {
            return color & RGB_MASK;
        }

        return mixChannel(color, teamRgb, RED_SHIFT, mask) << RED_SHIFT |
               mixChannel(color, teamRgb, GREEN_SHIFT, mask) << GREEN_SHIFT |
               mixChannel(color, teamRgb, BLUE_SHIFT, mask);
    }

    private static int mixChannel(int color, int teamRgb, int shift, int mask) {
        int value = color >>> shift & CHANNEL_MASK;
        int team = teamRgb >>> shift & CHANNEL_MASK;

        return (value * (CHANNEL_MASK - mask) + team * mask + CHANNEL_MASK / HALF) / CHANNEL_MASK;
    }

    /**
     * Composes one frame of a sheet in a team colour into packed {@code 0xAARRGGBB} pixels with straight alpha. The destination receives
     * the frame's rectangle in colour texels, row-major: {@code frame.getWidth() * colorWidth / atlasWidth} per row and
     * {@code frame.getHeight() * colorHeight / atlasHeight} rows.
     *
     * @param sheet       the sheet, with a colour layer and an optional team colour mask
     * @param frame       the frame index
     * @param teamColor   the team colour, packed {@code 0xRRGGBBAA}; its alpha is ignored
     * @param destination receives the composed pixels
     * @param offset      the index of the first pixel in the destination
     * @throws IllegalArgumentException  if the sheet has no colour layer or one of palette indices, or the frame does not cover whole colour texels
     * @throws IndexOutOfBoundsException if the sheet has no such frame or the destination has too little room
     * @throws IOException               if a layer's texels cannot be read
     */
    public static void composeArgb(@NotNull SpriteSheet sheet, int frame, int teamColor, int @NotNull [] destination, int offset) throws IOException {
        SpriteLayout layout = sheet.getLayout();
        SpriteFrame spriteFrame = layout.getFrame(frame);
        LayerStorage color = sheet.getLayer(LayerRoles.COLOR).getStorage();

        if (color instanceof PixelStorage pixels && pixels.getPixelFormat() == PixelFormat.INDEXED_8) {
            throw Exceptions.newIllegalArgumentException("A colour layer of palette indices composes only with a palette.");
        }

        int left = toTexel(spriteFrame.getAtlasX(), color.getWidth(), layout.getAtlasWidth());
        int top = toTexel(spriteFrame.getAtlasY(), color.getHeight(), layout.getAtlasHeight());
        int width = toTexel(spriteFrame.getWidth(), color.getWidth(), layout.getAtlasWidth());
        int height = toTexel(spriteFrame.getHeight(), color.getHeight(), layout.getAtlasHeight());

        color.readArgb(0, left, top, width, height, destination, offset);

        SheetLayer mask = sheet.findLayer(LayerRoles.TEAM_MASK);
        int[] maskValues = null;
        int teamRgb = teamColor >>> TEAM_RGB_SHIFT;

        if (mask != null) {
            maskValues = new int[width * height];
            readScalar(mask, color, left, top, width, height, maskValues, 0);
        }

        for (int index = 0; index < width * height; index++) {
            int pixel = destination[offset + index];

            if (pixel >>> ALPHA_SHIFT == 0) {
                destination[offset + index] = 0;

                continue;
            }

            destination[offset + index] = pixel & ~RGB_MASK | mix(pixel, teamRgb, maskValues != null ? maskValues[index] : 0);
        }
    }

    /**
     * Converts a position or size in layout units to colour texels.
     *
     * @param units      the layout units
     * @param texels     the texels of the storage along the axis
     * @param atlasUnits the layout units of the atlas along the axis
     * @return the texels
     * @throws IllegalArgumentException if the units do not cover whole texels
     */
    private static int toTexel(int units, int texels, int atlasUnits) {
        long scaled = (long) units * texels;

        if (scaled % atlasUnits != 0) {
            throw Exceptions.newIllegalArgumentException("{0} layout units are no whole number of texels at {1} texels per {2} units.",
                                                         units, texels, atlasUnits);
        }

        return (int) (scaled / atlasUnits);
    }

    /**
     * Reads a scalar layer over a rectangle of colour texels with one read of the layer texels it covers, then samples them at the nearest
     * texel: the red channel after the layer's swizzle, {@code 0} up to {@code 255}, row-major.
     */
    private static void readScalar(@NotNull SheetLayer layer, @NotNull LayerStorage color,
                                   int left, int top, int width, int height,
                                   int @NotNull [] destination, int offset) throws IOException {
        if (width == 0 || height == 0) {
            return;
        }

        LayerStorage storage = layer.getStorage();
        Channel source = layer.getSwizzle().getSource(Channel.RED);
        int storageLeft = toNearest(left, storage.getWidth(), color.getWidth());
        int storageTop = toNearest(top, storage.getHeight(), color.getHeight());
        int storageWidth = toNearest(left + width - 1, storage.getWidth(), color.getWidth()) - storageLeft + 1;
        int storageHeight = toNearest(top + height - 1, storage.getHeight(), color.getHeight()) - storageTop + 1;
        int[] texels = new int[storageWidth * storageHeight];

        storage.readArgb(0, storageLeft, storageTop, storageWidth, storageHeight, texels, 0);

        for (int row = 0; row < height; row++) {
            int texelRow = (toNearest(top + row, storage.getHeight(), color.getHeight()) - storageTop) * storageWidth;

            for (int column = 0; column < width; column++) {
                int texel = texels[texelRow + toNearest(left + column, storage.getWidth(), color.getWidth()) - storageLeft];

                destination[offset + row * width + column] = readChannel(texel, source);
            }
        }
    }

    /**
     * Returns the nearest texel of a layer for a colour texel along one axis.
     *
     * @param colorTexel  the colour texel
     * @param layerTexels the texels of the layer along the axis
     * @param colorTexels the texels of the colour layer along the axis
     * @return the layer texel
     */
    private static int toNearest(int colorTexel, int layerTexels, int colorTexels) {
        return (int) ((long) colorTexel * layerTexels / colorTexels);
    }

    /**
     * Reads one channel of a packed {@code 0xAARRGGBB} pixel, or a constant.
     *
     * @param pixel   the pixel
     * @param channel the channel or constant
     * @return the channel value, {@code 0} up to {@code 255}
     */
    private static int readChannel(int pixel, @NotNull Channel channel) {
        return switch (channel) {
            case RED -> pixel >>> RED_SHIFT & CHANNEL_MASK;
            case GREEN -> pixel >>> GREEN_SHIFT & CHANNEL_MASK;
            case BLUE -> pixel & CHANNEL_MASK;
            case ALPHA -> pixel >>> ALPHA_SHIFT;
            case ZERO -> 0;
            case ONE -> CHANNEL_MASK;
        };
    }


    private TeamColorComposer() {
    }
}
