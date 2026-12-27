package org.fogofwarlabs.sc4j.engine.client.render.image;

import org.fogofwarlabs.sc4j.engine.client.render.BlendFactor;
import org.fogofwarlabs.sc4j.engine.client.render.BlendMode;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.awt.*;
import java.awt.image.ColorModel;
import java.awt.image.Raster;
import java.awt.image.WritableRaster;

/**
 * Combines drawn pixels with the present ones as a {@link BlendMode} says, on the CPU: every channel is {@code source * sourceFactor +
 * destination * destinationFactor}, clamped to {@code 0} to {@code 1}, on the straight channels of both pixels. The drawn alpha is multiplied by
 * an opacity first, and the drawn colour channels too under a mode whose drawn colour factor is {@link BlendFactor#ONE}.
 */
final class BlendComposite implements Composite {
    private static final float CHANNEL_MAXIMUM = 255.0f;
    private static final int CHANNEL_MASK = 0xFF;

    private static final int ALPHA_SHIFT = 24;
    private static final int RED_SHIFT = 16;
    private static final int GREEN_SHIFT = 8;

    /**
     * The channels of a pixel in {@link #blend}: red, green, blue and alpha.
     */
    private static final int RED = 0;
    private static final int GREEN = 1;
    private static final int BLUE = 2;
    private static final int ALPHA = 3;
    private static final int CHANNELS = 4;

    /**
     * Composes the pixels of one drawing through the colour models of its source and its target.
     */
    private final class Context implements CompositeContext {
        private final @NotNull ColorModel sourceModel;
        private final @NotNull ColorModel destinationModel;

        private final float @NotNull [] source;
        private final float @NotNull [] destination;

        private Context(@NotNull ColorModel sourceModel, @NotNull ColorModel destinationModel) {
            this.sourceModel      = sourceModel;
            this.destinationModel = destinationModel;

            this.source      = new float[CHANNELS];
            this.destination = new float[CHANNELS];
        }

        /**
         * Composes the drawn pixels with the present ones into the output raster.
         *
         * @param src    the drawn pixels
         * @param dstIn  the present pixels
         * @param dstOut the raster the blended pixels are written to
         */
        @Override
        public void compose(@NotNull Raster src, @NotNull Raster dstIn, @NotNull WritableRaster dstOut) {
            int width = Math.min(src.getWidth(), Math.min(dstIn.getWidth(), dstOut.getWidth()));
            int height = Math.min(src.getHeight(), Math.min(dstIn.getHeight(), dstOut.getHeight()));
            Object sourcePixel = null;
            Object destinationPixel = null;

            for (int row = 0; row < height; row++) {
                for (int column = 0; column < width; column++) {
                    sourcePixel      = src.getDataElements(src.getMinX() + column, src.getMinY() + row, sourcePixel);
                    destinationPixel = dstIn.getDataElements(dstIn.getMinX() + column, dstIn.getMinY() + row, destinationPixel);

                    int blended = BlendComposite.this.blend(this.sourceModel.getRGB(sourcePixel), this.destinationModel.getRGB(destinationPixel),
                                                            this.source, this.destination);

                    destinationPixel = this.destinationModel.getDataElements(blended, destinationPixel);
                    dstOut.setDataElements(dstOut.getMinX() + column, dstOut.getMinY() + row, destinationPixel);
                }
            }
        }

        /**
         * Disposes resources: the context holds none.
         */
        @Override
        public void dispose() {
        }
    }


    private static float readChannel(int color, int shift) {
        return (color >>> shift & CHANNEL_MASK) / CHANNEL_MAXIMUM;
    }

    private static float findFactor(@NotNull BlendFactor factor, float @NotNull [] source, float @NotNull [] destination, int channel) {
        return switch (factor) {
            case ZERO -> 0;
            case ONE -> 1;
            case SOURCE_COLOR -> source[channel];
            case ONE_MINUS_SOURCE_COLOR -> 1 - source[channel];
            case SOURCE_ALPHA -> source[ALPHA];
            case ONE_MINUS_SOURCE_ALPHA -> 1 - source[ALPHA];
            case DESTINATION_COLOR -> destination[channel];
            case ONE_MINUS_DESTINATION_COLOR -> 1 - destination[channel];
            case DESTINATION_ALPHA -> destination[ALPHA];
            case ONE_MINUS_DESTINATION_ALPHA -> 1 - destination[ALPHA];
        };
    }

    private static int writeChannel(float value, int shift) {
        return Math.round(Math.clamp(value, 0, 1) * CHANNEL_MAXIMUM) << shift;
    }


    private final @NotNull BlendMode mode;
    private final float opacity;

    /**
     * Creates a {@link BlendComposite} instance.
     *
     * @param mode    the blend mode
     * @param opacity the opacity the drawn pixels are multiplied by, {@code 0} to {@code 1}
     */
    BlendComposite(@NotNull BlendMode mode, float opacity) {
        this.mode    = mode;
        this.opacity = opacity;
    }

    /**
     * Creates a context that composes pixels of the given colour models.
     *
     * @param srcColorModel the colour model of the drawn pixels
     * @param dstColorModel the colour model of the present pixels
     * @param hints         the rendering hints, unused
     * @return the created context
     */
    @Override
    public @NotNull CompositeContext createContext(@NotNull ColorModel srcColorModel, @NotNull ColorModel dstColorModel,
                                                   @Nullable RenderingHints hints) {
        return new Context(srcColorModel, dstColorModel);
    }

    /**
     * Blends one pixel.
     *
     * @param sourceColor      the drawn pixel, packed {@code 0xAARRGGBB} with straight alpha
     * @param destinationColor the present pixel, packed the same way
     * @param source           the scratch channels of the drawn pixel
     * @param destination      the scratch channels of the present pixel
     * @return the blended pixel, packed the same way
     */
    private int blend(int sourceColor, int destinationColor, float @NotNull [] source, float @NotNull [] destination) {
        float colorOpacity = this.mode.getSourceColor() == BlendFactor.ONE ? this.opacity : 1;

        source[RED]   = readChannel(sourceColor, RED_SHIFT) * colorOpacity;
        source[GREEN] = readChannel(sourceColor, GREEN_SHIFT) * colorOpacity;
        source[BLUE]  = readChannel(sourceColor, 0) * colorOpacity;
        source[ALPHA] = readChannel(sourceColor, ALPHA_SHIFT) * this.opacity;

        destination[RED]   = readChannel(destinationColor, RED_SHIFT);
        destination[GREEN] = readChannel(destinationColor, GREEN_SHIFT);
        destination[BLUE]  = readChannel(destinationColor, 0);
        destination[ALPHA] = readChannel(destinationColor, ALPHA_SHIFT);

        BlendMode blended = this.mode;
        float red = source[RED] * findFactor(blended.getSourceColor(), source, destination, RED) +
                    destination[RED] * findFactor(blended.getDestinationColor(), source, destination, RED);
        float green = source[GREEN] * findFactor(blended.getSourceColor(), source, destination, GREEN) +
                      destination[GREEN] * findFactor(blended.getDestinationColor(), source, destination, GREEN);
        float blue = source[BLUE] * findFactor(blended.getSourceColor(), source, destination, BLUE) +
                     destination[BLUE] * findFactor(blended.getDestinationColor(), source, destination, BLUE);
        float alpha = source[ALPHA] * findFactor(blended.getSourceAlpha(), source, destination, ALPHA) +
                      destination[ALPHA] * findFactor(blended.getDestinationAlpha(), source, destination, ALPHA);

        return writeChannel(alpha, ALPHA_SHIFT) | writeChannel(red, RED_SHIFT) | writeChannel(green, GREEN_SHIFT) | writeChannel(blue, 0);
    }
}
