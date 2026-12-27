package org.fogofwarlabs.sc4j.engine.resource.texel;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;

/**
 * Names how texels are stored, in resources and on graphics devices: uncompressed formats with whole bytes per texel, and block-compressed
 * formats that store {@value #BLOCK_DIMENSION} by {@value #BLOCK_DIMENSION} texel blocks of a fixed byte size. Texel data is tightly packed,
 * rows top first, blocks row-major. A size of compressed data covers whole blocks, so the width and height need not be multiples of
 * {@value #BLOCK_DIMENSION}.
 * <p>
 * Callers ask a format for its properties instead of listing formats, so a format added later fits the same calls.
 */
public enum TexelFormat {
    /**
     * One red byte.
     */
    R8(1, 1, false, false),
    /**
     * Red and green, one byte each.
     */
    RG8(2, 2, false, false),
    /**
     * Red, green, blue and alpha, one byte each, in that memory order.
     */
    RGBA8(4, 4, true, false),
    /**
     * Red, green, blue and alpha, one 32-bit float each.
     */
    RGBA32F(16, 4, true, false),
    /**
     * Block compression 1 (S3TC DXT1): colour with optional one-bit alpha, eight bytes per block.
     */
    BC1(8, 4, true, true),
    /**
     * Block compression 2 (S3TC DXT3): colour with explicit four-bit alpha, sixteen bytes per block.
     */
    BC2(16, 4, true, true),
    /**
     * Block compression 3 (S3TC DXT5): colour with interpolated alpha, sixteen bytes per block.
     */
    BC3(16, 4, true, true),
    /**
     * Block compression 4 (RGTC1): one red channel with interpolated values, eight bytes per block.
     */
    BC4(8, 1, false, true),
    /**
     * Block compression 5 (RGTC2): red and green channels with interpolated values, sixteen bytes per block.
     */
    BC5(16, 2, false, true),
    /**
     * Block compression 7 (BPTC): colour with alpha in one of eight block modes, sixteen bytes per block.
     */
    BC7(16, 4, true, true);

    /**
     * The width and height in texels of a block of a compressed format.
     */
    public static final int BLOCK_DIMENSION = 4;

    /**
     * Returns the size of a mip level along one axis.
     *
     * @param extent the width or height of level {@code 0}
     * @param level  the mip level, at least {@code 0}
     * @return the extent halved {@code level} times, at least {@code 1}
     * @throws IllegalArgumentException if the level is negative
     */
    public static int getLevelExtent(int extent, int level) {
        if (level < 0) {
            throw Exceptions.newIllegalArgumentException("A mip level is not negative: {0}", level);
        }

        return Math.max(1, level < Integer.SIZE ? extent >> level : 0);
    }


    private final int unitBytes;
    private final int channelCount;
    private final boolean alpha;
    private final boolean compressed;

    TexelFormat(int unitBytes, int channelCount, boolean alpha, boolean compressed) {
        this.unitBytes    = unitBytes;
        this.channelCount = channelCount;
        this.alpha        = alpha;
        this.compressed   = compressed;
    }

    /**
     * @return {@code true} if the format stores texel blocks, {@code false} if it stores single texels
     */
    public boolean isCompressed() {
        return this.compressed;
    }

    /**
     * @return the number of channels a texel has: {@code 1} for {@code R8} and {@code BC4}, {@code 2} for {@code RG8} and {@code BC5}, else {@code 4}
     */
    public int getChannelCount() {
        return this.channelCount;
    }

    /**
     * @return {@code true} if a texel has an alpha channel, {@code false} otherwise
     */
    public boolean hasAlpha() {
        return this.alpha;
    }

    /**
     * @return the bytes of one texel, or of one {@value #BLOCK_DIMENSION} by {@value #BLOCK_DIMENSION} block of a compressed format
     */
    public int getUnitBytes() {
        return this.unitBytes;
    }


    /**
     * Returns the bytes of a tightly packed rectangle of texels in this format: whole blocks for a compressed format.
     *
     * @param width  the width in texels
     * @param height the height in texels
     * @return the byte count
     * @throws IllegalArgumentException if a dimension is negative
     */
    public long getDataSize(int width, int height) {
        if (width < 0 || height < 0) {
            throw Exceptions.newIllegalArgumentException("A texel rectangle has no negative size: {0} by {1}", width, height);
        }

        if (!this.compressed) {
            return (long) width * height * this.unitBytes;
        }

        long blocksAcross = (width + BLOCK_DIMENSION - 1L) / BLOCK_DIMENSION;
        long blocksDown = (height + BLOCK_DIMENSION - 1L) / BLOCK_DIMENSION;

        return blocksAcross * blocksDown * this.unitBytes;
    }

    /**
     * Returns the bytes of one mip level of a picture in this format.
     *
     * @param width  the width of level {@code 0} in texels
     * @param height the height of level {@code 0} in texels
     * @param level  the mip level, at least {@code 0}
     * @return the byte count of the level ({@link #getDataSize} of the level's size, {@link #getLevelExtent})
     * @throws IllegalArgumentException if a dimension or the level is negative
     */
    public long getLevelSize(int width, int height, int level) {
        if (width < 0 || height < 0) {
            throw Exceptions.newIllegalArgumentException("A texel rectangle has no negative size: {0} by {1}", width, height);
        }

        return this.getDataSize(getLevelExtent(width, level), getLevelExtent(height, level));
    }

    /**
     * Checks whether a rectangle of an area covers whole blocks of this format: every rectangle of an uncompressed format, and for a compressed
     * one a rectangle that starts on block boundaries and ends on one or at the area's edge.
     *
     * @param x          the left texel
     * @param y          the top texel
     * @param width      the width in texels
     * @param height     the height in texels
     * @param areaWidth  the width of the area in texels, such as a texture level
     * @param areaHeight the height of the area in texels
     * @return {@code true} if the rectangle covers whole blocks, {@code false} otherwise
     */
    public boolean isBlockAligned(int x, int y, int width, int height, int areaWidth, int areaHeight) {
        if (!this.compressed) {
            return true;
        }

        return x % BLOCK_DIMENSION == 0 && y % BLOCK_DIMENSION == 0 &&
               (width % BLOCK_DIMENSION == 0 || x + width == areaWidth) && (height % BLOCK_DIMENSION == 0 || y + height == areaHeight);
    }
}
