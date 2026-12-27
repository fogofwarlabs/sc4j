package org.fogofwarlabs.sc4j.engine.resource.graphics;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

import java.util.Arrays;
import java.util.Map;

/**
 * Gives the pictures of each tile code of the engine map format in a tileset's {@link TileGraphics}: one or more tile indices per code, the
 * variants of that terrain. {@link #selectTile} picks the variant of a map tile from its position only; every view of a map shows the
 * same pictures.
 * <p>
 * The legend keeps its codes in the order it was given ({@link #getCodes()}), such as the order of a tileset definition.
 */
public final class TilesetLegend {
    /**
     * The multiplier of the tile column in the variant hash.
     */
    private static final int HORIZONTAL_HASH_FACTOR = 0x9E3779B1;
    /**
     * The multiplier of the tile row in the variant hash.
     */
    private static final int VERTICAL_HASH_FACTOR = 0x85EBCA77;
    /**
     * The multiplier of the first mixing step of the variant hash.
     */
    private static final int FIRST_MIX_FACTOR = 0x85EBCA6B;
    /**
     * The multiplier of the second mixing step of the variant hash.
     */
    private static final int SECOND_MIX_FACTOR = 0xC2B2AE35;
    /**
     * The shift that folds the high half of the variant hash into the low half, before and after the mixing steps.
     */
    private static final int HALF_MIX_SHIFT = 16;
    /**
     * The shift between the two mixing steps of the variant hash.
     */
    private static final int MIDDLE_MIX_SHIFT = 13;

    /**
     * Selects a variant from a tile position: a fixed hash of the column and the row, mixed in every bit, scaled to the variant count. The same
     * position always gives the same variant; neighbouring positions give unrelated ones.
     *
     * @param tileX        the column of the map tile
     * @param tileY        the row of the map tile
     * @param variantCount the number of variants, at least {@code 1}
     * @return the variant, {@code 0} up to the variant count minus one
     * @throws IllegalArgumentException if the variant count is less than {@code 1}
     */
    public static int selectVariant(int tileX, int tileY, int variantCount) {
        if (variantCount < 1) {
            throw Exceptions.newIllegalArgumentException("A tile has at least one variant, not {0}.", variantCount);
        }

        int hash = tileX * HORIZONTAL_HASH_FACTOR + tileY * VERTICAL_HASH_FACTOR;

        hash ^= hash >>> HALF_MIX_SHIFT;
        hash *= FIRST_MIX_FACTOR;
        hash ^= hash >>> MIDDLE_MIX_SHIFT;
        hash *= SECOND_MIX_FACTOR;
        hash ^= hash >>> HALF_MIX_SHIFT;

        return (int) (Integer.toUnsignedLong(hash) * variantCount >>> Integer.SIZE);
    }


    private final @NotNull String codes;
    private final int @NotNull [] @NotNull [] tiles;

    /**
     * Creates a {@link TilesetLegend} instance.
     *
     * @param tiles the tile indices of each code in legend order, at least one per code, each at least {@code 0}; copied
     * @throws IllegalArgumentException if a code has no tile index or a negative one
     */
    public TilesetLegend(@NotNull Map<@NotNull Character, int @NotNull []> tiles) {
        StringBuilder codes = new StringBuilder(tiles.size());
        int[][] variants = new int[tiles.size()][];

        for (Map.Entry<Character, int[]> entry : tiles.entrySet()) {
            int[] indices = entry.getValue();

            if (indices.length == 0 || Arrays.stream(indices).anyMatch(index -> index < 0)) {
                throw Exceptions.newIllegalArgumentException("The tile code {0} needs tile indices of at least 0: {1}",
                                                             entry.getKey(), Arrays.toString(indices));
            }

            variants[codes.length()] = indices.clone();
            codes.append(entry.getKey().charValue());
        }

        this.codes = codes.toString();
        this.tiles = variants;
    }

    /**
     * @return the tile codes the legend has pictures for, in legend order
     */
    public @NotNull String getCodes() {
        return this.codes;
    }

    /**
     * @param code the tile code
     * @return {@code true} if the legend has pictures for the code, {@code false} otherwise
     */
    public boolean hasCode(char code) {
        return this.codes.indexOf(code) >= 0;
    }

    /**
     * Returns the number of variants of a tile code.
     *
     * @param code the tile code
     * @return the number of tile indices of the code, at least {@code 1}
     * @throws IllegalArgumentException if the legend has no pictures for the code
     */
    public int getVariantCount(char code) {
        return this.requireTiles(code).length;
    }

    /**
     * Returns one variant of a tile code.
     *
     * @param code    the tile code
     * @param variant the variant, {@code 0} up to {@link #getVariantCount} minus one
     * @return the tile index of the variant
     * @throws IllegalArgumentException  if the legend has no pictures for the code
     * @throws IndexOutOfBoundsException if the code has no such variant
     */
    public int getTile(char code, int variant) {
        int[] indices = this.requireTiles(code);

        if (variant < 0 || variant >= indices.length) {
            throw Exceptions.newIndexOutOfBoundsException("The tile code {0} has no variant {1}; it has {2}.", code, variant, indices.length);
        }

        return indices[variant];
    }

    /**
     * Selects the picture of a map tile: the variant of its code that the tile position picks ({@link #selectVariant}).
     *
     * @param code  the tile code
     * @param tileX the column of the map tile
     * @param tileY the row of the map tile
     * @return the tile index
     * @throws IllegalArgumentException if the legend has no pictures for the code
     */
    public int selectTile(char code, int tileX, int tileY) {
        int[] indices = this.requireTiles(code);

        return indices[selectVariant(tileX, tileY, indices.length)];
    }

    private int @NotNull [] requireTiles(char code) {
        int position = this.codes.indexOf(code);

        if (position < 0) {
            throw Exceptions.newIllegalArgumentException("The tileset has no pictures for the tile code {0}.", code);
        }

        return this.tiles[position];
    }
}
