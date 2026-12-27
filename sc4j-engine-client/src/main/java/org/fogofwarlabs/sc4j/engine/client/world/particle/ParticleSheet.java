package org.fogofwarlabs.sc4j.engine.client.world.particle;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.resource.graphics.Picture;
import org.fogofwarlabs.sc4j.engine.resource.graphics.PixelFormat;
import org.fogofwarlabs.sc4j.engine.resource.graphics.PixelStorage;
import org.jetbrains.annotations.NotNull;

/**
 * Holds the pictures of particles as one RGBA picture of equal frames: the frames run left to right, then top to bottom. A style shows one
 * frame per particle or plays the frames over the life ({@link ParticleStyle.Builder#setFrameCycles}). The sheet holds no device resource: a
 * particle system uploads the picture when it first draws it.
 */
public final class ParticleSheet {
    /**
     * The width and height of the frame of {@link #SOFT_DOT} in pixels.
     */
    public static final int SOFT_DOT_SIZE = 32;
    /**
     * The sheet of a white dot that fades out softly from its middle to its edge, the sheet of a style without one of its own.
     */
    public static final @NotNull ParticleSheet SOFT_DOT = new ParticleSheet(createSoftDot(), 1, 1);

    private static final int OPAQUE_WHITE = 0xFFFFFF;
    private static final int ALPHA_SHIFT = 24;
    private static final float BYTE_RANGE = 255;
    private static final float HALF = 0.5f;

    /**
     * Creates the picture of the soft dot: white with an alpha of {@code (1 - r²)²} at the share {@code r} of the radius.
     */
    private static @NotNull Picture createSoftDot() {
        int[] colors = new int[SOFT_DOT_SIZE * SOFT_DOT_SIZE];
        float radius = SOFT_DOT_SIZE * HALF;

        for (int row = 0; row < SOFT_DOT_SIZE; row++) {
            for (int column = 0; column < SOFT_DOT_SIZE; column++) {
                float offsetX = (column + HALF - radius) / radius;
                float offsetY = (row + HALF - radius) / radius;
                float falloff = Math.max(0, 1 - (offsetX * offsetX + offsetY * offsetY));
                int alpha = Math.round(falloff * falloff * BYTE_RANGE);

                colors[row * SOFT_DOT_SIZE + column] = alpha << ALPHA_SHIFT | OPAQUE_WHITE;
            }
        }

        return new Picture(PixelStorage.ofRgba(SOFT_DOT_SIZE, SOFT_DOT_SIZE, colors));
    }


    private final @NotNull Picture picture;

    private final int columnCount;
    private final int rowCount;

    /**
     * Creates a {@link ParticleSheet} instance.
     *
     * @param picture     the picture of the frames, of the format {@link PixelFormat#RGBA_8888}
     * @param columnCount the number of frames across
     * @param rowCount    the number of frames down
     * @throws IllegalArgumentException if the picture is not an RGBA picture or its size is not a whole number of frames
     */
    public ParticleSheet(@NotNull Picture picture, int columnCount, int rowCount) {
        int width = picture.getWidth();
        int height = picture.getHeight();

        if (picture.getColor().getPixelFormat() != PixelFormat.RGBA_8888 || columnCount <= 0 || rowCount <= 0 || width % columnCount != 0 ||
            height % rowCount != 0) {
            throw Exceptions.newIllegalArgumentException("The particle picture of {0}x{1} is no RGBA picture of {2}x{3} frames.", width, height,
                                                         columnCount, rowCount);
        }

        this.picture = picture;

        this.columnCount = columnCount;
        this.rowCount    = rowCount;
    }

    /**
     * @return the picture of the frames
     */
    public @NotNull Picture getPicture() {
        return this.picture;
    }

    /**
     * @return the number of frames across
     */
    public int getColumnCount() {
        return this.columnCount;
    }

    /**
     * @return the number of frames down
     */
    public int getRowCount() {
        return this.rowCount;
    }

    /**
     * @return the number of frames
     */
    public int getFrameCount() {
        return this.columnCount * this.rowCount;
    }
}
