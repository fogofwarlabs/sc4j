package org.fogofwarlabs.sc4j.engine.terrain;

import org.fogofwarlabs.sc4j.engine.map.grid.GridTopology;
import org.fogofwarlabs.sc4j.engine.map.grid.IsometricGridTopology;
import org.fogofwarlabs.sc4j.engine.map.grid.SquareGridTopology;
import org.fogofwarlabs.sc4j.engine.resource.graphics.TilesetLegend;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Tests that {@link StandardBoundaryTileSelector} gives each cell the tile of the highest ground of its corners over the highest ground of its
 * other corners for the case of the corners that have the highest ground, on square and diamond grids.
 */
final class StandardBoundaryTileSelectorTest {
    private static final char LOWLAND = '.';
    private static final char WATER = '~';
    private static final char ROCK = '#';

    private static final int LOWLAND_GROUND = 0;
    private static final int WATER_GROUND = 1;
    private static final int ROCK_GROUND = 2;

    private static final int BOUNDARY_CASE_COUNT = 14;
    private static final int FULL_CASE = 15;
    private static final int FIRST_AND_LAST_CORNER_CASE = 0b1001;

    private static final int LOWLAND_FIRST_TILE = 0;
    private static final int WATER_FIRST_TILE = 50;
    private static final int ROCK_FIRST_TILE = 100;
    private static final int ROCK_VARIANTS = 2;

    private static final int MAP_SIZE = 5;
    private static final int CORNER_GRID_SIZE = MAP_SIZE + 1;
    private static final int CENTER = 2;
    private static final int BORDER = 2;

    private static final int SQUARE_CELL_SIZE = 32;
    private static final int DIAMOND_WIDTH = 64;
    private static final int DIAMOND_HEIGHT = 32;

    /**
     * Returns the number of tiles of a variant of a ground: the ground alone and {@value #BOUNDARY_CASE_COUNT} boundary tiles per lower ground.
     */
    private static int countVariantTiles(int ground) {
        return 1 + ground * BOUNDARY_CASE_COUNT;
    }

    /**
     * Creates the tile indices of a ground: its variants one after another.
     */
    private static int @NotNull [] createTiles(int firstTile, int ground, int variantCount) {
        int[] tiles = new int[variantCount * countVariantTiles(ground)];

        for (int index = 0; index < tiles.length; index++) {
            tiles[index] = firstTile + index;
        }

        return tiles;
    }

    /**
     * Creates the corner grids of a square and a diamond map of {@value #MAP_SIZE} by {@value #MAP_SIZE} cells.
     */
    private static @NotNull List<@NotNull GridTopology> createCornerGrids() {
        return List.of(new SquareGridTopology(SQUARE_CELL_SIZE, CORNER_GRID_SIZE, CORNER_GRID_SIZE),
                       new IsometricGridTopology(DIAMOND_WIDTH, DIAMOND_HEIGHT, CORNER_GRID_SIZE, CORNER_GRID_SIZE));
    }

    /**
     * Creates a ground layer of lowland on every corner.
     */
    private static @NotNull TerrainLayer createGrounds(@NotNull GridTopology cornerGrid) {
        TerrainLayer grounds = new TerrainLayer(cornerGrid, TerrainLayerKey.TILE.getMaximumValue());

        for (int row = 0; row < cornerGrid.getRowCount(); row++) {
            for (int column = 0; column < cornerGrid.getColumnCount(); column++) {
                grounds.set(column, row, LOWLAND);
            }
        }

        return grounds;
    }

    /**
     * Returns the corners of a cell that lie on the world position of the first corner of another cell, one bit per corner.
     */
    private static int findSharedCorners(@NotNull GridTopology cornerGrid, int column, int row, int cornerColumn, int cornerRow) {
        int cornerX = cornerGrid.getCornerX(cornerColumn, cornerRow, 0);
        int cornerY = cornerGrid.getCornerY(cornerColumn, cornerRow, 0);
        int corners = 0;

        for (int corner = 0; corner < cornerGrid.getCornerCount(); corner++) {
            if (cornerGrid.getCornerX(column, row, corner) == cornerX && cornerGrid.getCornerY(column, row, corner) == cornerY) {
                corners |= 1 << corner;
            }
        }

        return corners;
    }

    /**
     * Returns the rock tile of a cell for a case of its corners over a lower ground.
     */
    private static int selectRock(int column, int row, int lower, int corners) {
        int variant = TilesetLegend.selectVariant(column, row, ROCK_VARIANTS);
        int tile = corners == FULL_CASE ? 0 : 1 + lower * BOUNDARY_CASE_COUNT + corners - 1;

        return ROCK_FIRST_TILE + variant * countVariantTiles(ROCK_GROUND) + tile;
    }

    /**
     * Returns the water tile of a case of its corners over lowland.
     */
    private static int selectWater(int corners) {
        return WATER_FIRST_TILE + 1 + LOWLAND_GROUND * BOUNDARY_CASE_COUNT + corners - 1;
    }


    private final @NotNull StandardBoundaryTileSelector selector;

    StandardBoundaryTileSelectorTest() {
        Map<Character, int[]> tiles = new LinkedHashMap<>();

        tiles.put(LOWLAND, createTiles(LOWLAND_FIRST_TILE, LOWLAND_GROUND, 1));
        tiles.put(WATER, createTiles(WATER_FIRST_TILE, WATER_GROUND, 1));
        tiles.put(ROCK, createTiles(ROCK_FIRST_TILE, ROCK_GROUND, ROCK_VARIANTS));

        this.selector = new StandardBoundaryTileSelector(new TilesetLegend(tiles));
    }

    @Test
    void select_tile_should_change_only_the_four_cells_around_a_raised_corner() {
        for (GridTopology cornerGrid : createCornerGrids()) {
            TerrainLayer grounds = createGrounds(cornerGrid);
            int changedCells = 0;

            grounds.set(CENTER, CENTER, ROCK);

            for (int row = 0; row < MAP_SIZE; row++) {
                for (int column = 0; column < MAP_SIZE; column++) {
                    int corners = findSharedCorners(cornerGrid, column, row, CENTER, CENTER);
                    int expected = corners == 0 ? LOWLAND_FIRST_TILE : selectRock(column, row, LOWLAND_GROUND, corners);

                    Assertions.assertEquals(expected, this.selector.selectTile(grounds, column, row), cornerGrid + " " + column + ", " + row);

                    if (corners != 0) {
                        changedCells++;
                    }
                }
            }

            Assertions.assertEquals(4, changedCells, cornerGrid.toString());
            Assertions.assertEquals(selectRock(CENTER, CENTER, LOWLAND_GROUND, 0b0001), this.selector.selectTile(grounds, CENTER, CENTER));
            Assertions.assertEquals(selectRock(CENTER - 1, CENTER, LOWLAND_GROUND, 0b0010), this.selector.selectTile(grounds, CENTER - 1, CENTER));
            Assertions.assertEquals(selectRock(CENTER - 1, CENTER - 1, LOWLAND_GROUND, 0b0100), this.selector.selectTile(grounds, CENTER - 1, CENTER - 1));
            Assertions.assertEquals(selectRock(CENTER, CENTER - 1, LOWLAND_GROUND, 0b1000), this.selector.selectTile(grounds, CENTER, CENTER - 1));
        }
    }

    @Test
    void select_tile_should_end_a_straight_border_on_the_edges_of_the_cells_across_it() {
        for (GridTopology cornerGrid : createCornerGrids()) {
            TerrainLayer grounds = createGrounds(cornerGrid);

            for (int row = 0; row < CORNER_GRID_SIZE; row++) {
                for (int column = 0; column <= BORDER; column++) {
                    grounds.set(column, row, ROCK);
                }
            }

            for (int row = 0; row < MAP_SIZE; row++) {
                for (int column = 0; column < MAP_SIZE; column++) {
                    int expected;

                    if (column < BORDER) {
                        expected = selectRock(column, row, LOWLAND_GROUND, FULL_CASE);
                    } else if (column == BORDER) {
                        expected = selectRock(column, row, LOWLAND_GROUND, FIRST_AND_LAST_CORNER_CASE);
                    } else {
                        expected = LOWLAND_FIRST_TILE;
                    }

                    Assertions.assertEquals(expected, this.selector.selectTile(grounds, column, row), cornerGrid + " " + column + ", " + row);
                }
            }
        }
    }

    @Test
    void select_tile_should_show_the_highest_corner_ground_over_the_next_lower_one() {
        TerrainLayer grounds = createGrounds(new SquareGridTopology(SQUARE_CELL_SIZE, CORNER_GRID_SIZE, CORNER_GRID_SIZE));

        grounds.set(CENTER + 1, CENTER, WATER);
        grounds.set(CENTER + 1, CENTER + 1, ROCK);
        grounds.set(CENTER, CENTER + 1, ROCK);

        int rockOverWater = this.selector.selectTile(grounds, CENTER, CENTER);

        Assertions.assertEquals(selectRock(CENTER, CENTER, WATER_GROUND, 0b1100), rockOverWater);
        Assertions.assertNotEquals(selectRock(CENTER, CENTER, LOWLAND_GROUND, 0b1100), rockOverWater);
        Assertions.assertEquals(selectRock(CENTER + 1, CENTER, WATER_GROUND, 0b1000), this.selector.selectTile(grounds, CENTER + 1, CENTER));
        Assertions.assertEquals(selectWater(0b0100), this.selector.selectTile(grounds, CENTER, CENTER - 1));
        Assertions.assertEquals(selectWater(0b1000), this.selector.selectTile(grounds, CENTER + 1, CENTER - 1));
        Assertions.assertEquals(selectRock(CENTER - 1, CENTER, LOWLAND_GROUND, 0b0100), this.selector.selectTile(grounds, CENTER - 1, CENTER));
        Assertions.assertEquals(LOWLAND_FIRST_TILE, this.selector.selectTile(grounds, CENTER - 1, CENTER - 1));
    }

    @Test
    void select_tiles_should_fill_a_tile_layer_with_the_tile_of_every_cell() {
        TerrainLayer grounds = createGrounds(new SquareGridTopology(SQUARE_CELL_SIZE, CORNER_GRID_SIZE, CORNER_GRID_SIZE));
        TerrainLayer tiles = new TerrainLayer(new SquareGridTopology(SQUARE_CELL_SIZE, MAP_SIZE, MAP_SIZE), TerrainLayerKey.TILE.getMaximumValue());

        grounds.set(0, MAP_SIZE, ROCK);

        this.selector.selectTiles(grounds, tiles);

        for (int row = 0; row < MAP_SIZE; row++) {
            for (int column = 0; column < MAP_SIZE; column++) {
                Assertions.assertEquals(this.selector.selectTile(grounds, column, row), tiles.get(column, row));
            }
        }

        Assertions.assertEquals(selectRock(0, MAP_SIZE - 1, LOWLAND_GROUND, 0b1000), tiles.get(0, MAP_SIZE - 1));
        Assertions.assertEquals(LOWLAND_FIRST_TILE, tiles.get(1, MAP_SIZE - 1));
        Assertions.assertThrows(IllegalArgumentException.class, () -> this.selector.selectTiles(grounds, grounds));
        Assertions.assertEquals(ROCK, grounds.get(0, MAP_SIZE));
    }

    @Test
    void select_tile_should_reject_grounds_without_tiles_and_cells_outside_the_map() {
        TerrainLayer grounds = createGrounds(new SquareGridTopology(SQUARE_CELL_SIZE, CORNER_GRID_SIZE, CORNER_GRID_SIZE));
        TerrainLayer uneven = createGrounds(grounds.getGrid());
        Map<Character, int[]> unevenTiles = new LinkedHashMap<>();

        unevenTiles.put(LOWLAND, new int[]{0});
        unevenTiles.put(ROCK, new int[]{1, 2});

        StandardBoundaryTileSelector unevenSelector = new StandardBoundaryTileSelector(new TilesetLegend(unevenTiles));

        grounds.set(1, 1, 'x');
        uneven.set(1, 1, ROCK);

        Assertions.assertThrows(IllegalArgumentException.class, () -> this.selector.selectTile(grounds, 0, 0));
        Assertions.assertEquals(LOWLAND_FIRST_TILE, this.selector.selectTile(grounds, MAP_SIZE - 1, MAP_SIZE - 1));
        Assertions.assertThrows(IllegalArgumentException.class, () -> unevenSelector.selectTile(uneven, 0, 0));
        Assertions.assertEquals(0, unevenSelector.selectTile(uneven, MAP_SIZE - 1, MAP_SIZE - 1));
        Assertions.assertThrows(IndexOutOfBoundsException.class, () -> this.selector.selectTile(grounds, MAP_SIZE, 0));
        Assertions.assertThrows(IndexOutOfBoundsException.class, () -> this.selector.selectTile(grounds, 0, -1));
    }
}
