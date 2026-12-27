package org.fogofwarlabs.sc4j.engine.resource.graphics;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Tests the tile pictures of tile codes: variants per code in legend order, a selection that depends on the tile position only, mixes
 * neighbouring positions, and the failures of unknown codes.
 */
final class TilesetLegendTest {
    private static final int SAMPLE_SIZE = 16;

    /**
     * The side of the square of positions the neighbour test samples.
     */
    private static final int NEIGHBOUR_SAMPLE_SIZE = 32;
    /**
     * The largest difference of the share of equal neighbouring variants from one in the variant count.
     */
    private static final double NEIGHBOUR_TOLERANCE = 0.08;

    @Test
    void select_tile_should_pick_variants_of_the_code_from_the_position_only() {
        Map<Character, int[]> tiles = new LinkedHashMap<>();

        tiles.put('.', new int[]{0, 1, 2});
        tiles.put('#', new int[]{5});

        TilesetLegend legend = new TilesetLegend(tiles);
        Set<Integer> chosen = new HashSet<>();

        for (int tileY = 0; tileY < SAMPLE_SIZE; tileY++) {
            for (int tileX = 0; tileX < SAMPLE_SIZE; tileX++) {
                int tile = legend.selectTile('.', tileX, tileY);

                Assertions.assertEquals(tile, legend.selectTile('.', tileX, tileY));
                Assertions.assertEquals(5, legend.selectTile('#', tileX, tileY));

                chosen.add(tile);
            }
        }

        Assertions.assertEquals(Set.of(0, 1, 2), chosen);
        Assertions.assertEquals(".#", legend.getCodes());
        Assertions.assertEquals(3, legend.getVariantCount('.'));
        Assertions.assertEquals(2, legend.getTile('.', 2));
        Assertions.assertTrue(legend.hasCode('#'));
        Assertions.assertFalse(legend.hasCode(','));
    }

    @Test
    void select_variant_should_pick_unrelated_variants_for_neighbouring_positions() {
        for (int variantCount : new int[]{2, 4, 8}) {
            int horizontal = 0;
            int vertical = 0;

            for (int tileY = 0; tileY < NEIGHBOUR_SAMPLE_SIZE; tileY++) {
                for (int tileX = 0; tileX < NEIGHBOUR_SAMPLE_SIZE; tileX++) {
                    int variant = TilesetLegend.selectVariant(tileX, tileY, variantCount);

                    horizontal += variant == TilesetLegend.selectVariant(tileX + 1, tileY, variantCount) ? 1 : 0;
                    vertical += variant == TilesetLegend.selectVariant(tileX, tileY + 1, variantCount) ? 1 : 0;
                }
            }

            double expected = 1.0 / variantCount;
            double samples = NEIGHBOUR_SAMPLE_SIZE * NEIGHBOUR_SAMPLE_SIZE;

            Assertions.assertEquals(expected, horizontal / samples, NEIGHBOUR_TOLERANCE, "horizontal neighbours of " + variantCount + " variants");
            Assertions.assertEquals(expected, vertical / samples, NEIGHBOUR_TOLERANCE, "vertical neighbours of " + variantCount + " variants");
        }

        Assertions.assertThrows(IllegalArgumentException.class, () -> TilesetLegend.selectVariant(0, 0, 0));
    }

    @Test
    void select_tile_should_reject_codes_without_pictures() {
        TilesetLegend legend = new TilesetLegend(Map.of('.', new int[]{0}));

        Assertions.assertThrows(IllegalArgumentException.class, () -> legend.selectTile(',', 0, 0));
        Assertions.assertThrows(IndexOutOfBoundsException.class, () -> legend.getTile('.', 1));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new TilesetLegend(Map.of('.', new int[0])));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new TilesetLegend(Map.of('.', new int[]{-1})));
    }
}
