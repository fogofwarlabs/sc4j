package org.fogofwarlabs.sc4j.engine.client.world.layer;

import org.fogofwarlabs.sc4j.engine.client.SkirmishSessionScenario;
import org.fogofwarlabs.sc4j.engine.map.grid.IsometricGridTopology;
import org.fogofwarlabs.sc4j.engine.terrain.GameTerrain;
import org.fogofwarlabs.sc4j.engine.terrain.TerrainGrid;
import org.fogofwarlabs.sc4j.engine.terrain.TerrainLayerKey;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Tests the tile cache of the terrain layers on the game terrain of a skirmish map and of an isometric map: a tile is computed once until a change
 * of a layer it is computed from marks it, a change of walk cells marks the tiles that hold them, and a closed cache no longer hears the terrain.
 */
final class TerrainTileCacheTest {
    private static final int WALK_DIVISIONS = 4;
    private static final int COLUMNS = 4;
    private static final int ROWS = 3;
    private static final char WALL_CODE = '#';

    private static final int ISOMETRIC_TILE_WIDTH = 64;
    private static final int ISOMETRIC_TILE_HEIGHT = 32;
    private static final int ISOMETRIC_WALK_DIVISIONS = 2;

    private final @NotNull List<@NotNull String> computed;

    TerrainTileCacheTest() {
        this.computed = new ArrayList<>();
    }

    @Test
    void a_tile_is_computed_once_until_a_change_of_its_layer_marks_it() throws IOException {
        GameTerrain terrain = new SkirmishSessionScenario().getView().getTerrain();

        try (TerrainTileCache cache = this.createCache(terrain, TerrainLayerKey.TILE)) {
            int ground = cache.get(1, 1);

            Assertions.assertEquals(terrain.get(TerrainLayerKey.TILE, 1, 1), ground, "the value of the tile layer");
            Assertions.assertEquals(ground, cache.get(1, 1));
            Assertions.assertEquals(List.of("1 1"), this.computed, "read once");

            terrain.set(TerrainLayerKey.TILE, 2, 1, WALL_CODE);
            terrain.setBuildable(1, 1, false);

            Assertions.assertEquals(ground, cache.get(1, 1), "a layer the cache does not read marks no tile");
            Assertions.assertEquals(WALL_CODE, cache.get(2, 1));
            Assertions.assertEquals(List.of("1 1", "2 1"), this.computed);

            terrain.fill(TerrainLayerKey.TILE, 1, 1, 2, 1, WALL_CODE);

            Assertions.assertEquals(WALL_CODE, cache.get(1, 1), "the tile shows its new code");
            Assertions.assertEquals(WALL_CODE, cache.get(2, 1));
            Assertions.assertEquals(List.of("1 1", "2 1", "1 1", "2 1"), this.computed, "the heard rectangle is computed again");
            Assertions.assertThrows(IndexOutOfBoundsException.class, () -> cache.get(-1, 0));
        }
    }

    @Test
    void a_change_of_walk_cells_marks_the_tiles_that_hold_them() throws IOException {
        GameTerrain terrain = new SkirmishSessionScenario().getView().getTerrain();

        try (TerrainTileCache cache = this.createCache(terrain, TerrainLayerKey.ELEVATION)) {
            this.readAll(cache);
            this.computed.clear();
            terrain.setElevation(2 * WALK_DIVISIONS + WALK_DIVISIONS - 1, WALK_DIVISIONS, 1);
            this.readAll(cache);

            Assertions.assertEquals(List.of("2 1"), this.computed, "only the tile that holds the walk cell");

            this.computed.clear();
            terrain.fill(TerrainLayerKey.ELEVATION, WALK_DIVISIONS - 1, 2 * WALK_DIVISIONS, 2, 1, 1);
            this.readAll(cache);

            Assertions.assertEquals(List.of("0 2", "1 2"), this.computed, "the tiles of a walk rectangle across a tile edge");
        }
    }

    @Test
    void a_change_of_walk_cells_marks_the_tiles_that_hold_them_on_an_isometric_terrain() {
        IsometricGridTopology tiles = new IsometricGridTopology(ISOMETRIC_TILE_WIDTH, ISOMETRIC_TILE_HEIGHT, COLUMNS, ROWS);
        TerrainGrid map = new TerrainGrid(tiles, tiles.subdivide(ISOMETRIC_WALK_DIVISIONS));

        map.seal();

        GameTerrain terrain = new GameTerrain(map);

        try (TerrainTileCache cache = this.createCache(terrain, TerrainLayerKey.ELEVATION)) {
            this.readAll(cache);
            this.computed.clear();
            terrain.setElevation(2 * ISOMETRIC_WALK_DIVISIONS + 1, ISOMETRIC_WALK_DIVISIONS + 1, 1);
            this.readAll(cache);

            Assertions.assertEquals(List.of("2 1"), this.computed, "only the tile that holds the walk cell");

            this.computed.clear();
            terrain.fill(TerrainLayerKey.ELEVATION, ISOMETRIC_WALK_DIVISIONS + 1, 2 * ISOMETRIC_WALK_DIVISIONS, 2, 1, 1);
            this.readAll(cache);

            Assertions.assertEquals(List.of("1 2", "2 2"), this.computed, "the tiles of a walk rectangle across a tile edge");
        }
    }

    @Test
    void a_closed_cache_no_longer_hears_the_terrain() throws IOException {
        GameTerrain terrain = new SkirmishSessionScenario().getView().getTerrain();
        TerrainTileCache cache = this.createCache(terrain, TerrainLayerKey.TILE);
        int ground = cache.get(1, 1);

        cache.close();
        terrain.set(TerrainLayerKey.TILE, 1, 1, WALL_CODE);

        Assertions.assertEquals(ground, cache.get(1, 1));

        cache.clear();

        Assertions.assertEquals(WALL_CODE, cache.get(1, 1), "a cleared cache computes every tile again");
    }

    private @NotNull TerrainTileCache createCache(@NotNull GameTerrain terrain, @NotNull TerrainLayerKey key) {
        return new TerrainTileCache(terrain, List.of(key), (read, column, row) -> {
            this.computed.add(column + " " + row);

            return read.get(TerrainLayerKey.TILE, column, row);
        });
    }

    private void readAll(@NotNull TerrainTileCache cache) {
        for (int row = 0; row < ROWS; row++) {
            for (int column = 0; column < COLUMNS; column++) {
                cache.get(column, row);
            }
        }
    }
}
