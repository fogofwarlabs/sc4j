package org.fogofwarlabs.sc4j.engine.client.render;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;

/**
 * Names the texel layout of a {@link Texture}, {@link TextureArray} or {@link TextureBuffer}: uncompressed formats with whole bytes per texel,
 * and the block compressed formats that store {@value #BLOCK_SIZE} by {@value #BLOCK_SIZE} texel blocks. Texel data is tightly packed, rows
 * top first.
 */
public enum TextureFormat {
    /**
     * Red, green, blue and alpha, one byte each.
     */
    RGBA8(4, false),
    /**
     * One red byte, for example a distance field, an indexed color or a mask.
     */
    R8(1, false),
    /**
     * Red and green, one byte each.
     */
    RG8(2, false),
    /**
     * Red, green, blue and alpha, one 32-bit float each; for {@link TextureBuffer}s of shader data.
     */
    RGBA32F(16, false),
    /**
     * Block compression 1 (DXT1): eight bytes per block, one bit alpha.
     */
    BC1(8, true),
    /**
     * Block compression 2 (DXT3): sixteen bytes per block, explicit alpha.
     */
    BC2(16, true),
    /**
     * Block compression 3 (DXT5): sixteen bytes per block, interpolated alpha.
     */
    BC3(16, true);

    /**
     * The width and height in texels of a block of a compressed format.
     */
    public static final int BLOCK_SIZE = 4;

    private final int unitBytes;
    private final boolean compressed;

    TextureFormat(int unitBytes, boolean compressed) {
        this.unitBytes  = unitBytes;
        this.compressed = compressed;
    }

    /**
     * @return {@code true} if the format stores texel blocks, {@code false} if it stores single texels
     */
    public boolean isCompressed() {
        return this.compressed;
    }

    /**
     * @return the bytes of one texel, or of one {@value #BLOCK_SIZE} by {@value #BLOCK_SIZE} block of a compressed format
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
    public int getDataSize(int width, int height) {
        if (width < 0 || height < 0) {
            throw Exceptions.newIllegalArgumentException("A texel rectangle has no negative size: {0} by {1}", width, height);
        }

        if (!this.compressed) {
            return width * height * this.unitBytes;
        }

        int blocksAcross = (width + BLOCK_SIZE - 1) / BLOCK_SIZE;
        int blocksDown = (height + BLOCK_SIZE - 1) / BLOCK_SIZE;

        return blocksAcross * blocksDown * this.unitBytes;
    }
}
