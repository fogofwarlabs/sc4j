package org.fogofwarlabs.sc4j.engine.terrain;

import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.MovementLayer;
import org.fogofwarlabs.sc4j.engine.map.grid.SquareGridTopology;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * Tests the terrain layers: passability per movement layer over the walk cells, buildability over the tiles, elevations, cells outside the map
 * and the grids of the terrain.
 */
final class TerrainGridTest {
    private static final int TILE_SIZE = 32;
    private static final int WALK_DIVISIONS = 4;
    private static final int WIDTH = 3;
    private static final int HEIGHT = 2;

    private static final @NotNull MovementLayer NAVAL = new MovementLayer(ContentId.of("test", "naval"));

    private static @NotNull TerrainGrid createTerrain() {
        SquareGridTopology tiles = new SquareGridTopology(TILE_SIZE, WIDTH, HEIGHT);

        return new TerrainGrid(tiles, tiles.subdivide(WALK_DIVISIONS));
    }


    @Test
    void passability_is_kept_per_movement_layer() {
        TerrainGrid terrain = createTerrain();

        Assertions.assertNull(terrain.findPassability(MovementLayer.GROUND));
        Assertions.assertFalse(terrain.isPassable(MovementLayer.GROUND, 0, 0));

        terrain.setPassable(MovementLayer.GROUND, 11, 7, true);
        terrain.setPassable(NAVAL, 0, 0, true);

        Assertions.assertTrue(terrain.isPassable(MovementLayer.GROUND, 11, 7));
        Assertions.assertFalse(terrain.isPassable(NAVAL, 11, 7));
        Assertions.assertTrue(terrain.isPassable(NAVAL, 0, 0));
        Assertions.assertFalse(terrain.isPassable(MovementLayer.GROUND, 0, 0));
        Assertions.assertFalse(terrain.isPassable(MovementLayer.GROUND, 12, 7));
        Assertions.assertFalse(terrain.isPassable(MovementLayer.AIR, 0, 0));
        Assertions.assertEquals(List.of(MovementLayer.GROUND, NAVAL), terrain.getMovementLayers());
        Assertions.assertThrows(IndexOutOfBoundsException.class, () -> terrain.setPassable(MovementLayer.GROUND, 12, 0, true));
    }

    @Test
    void buildability_and_elevation_read_zero_outside_the_map() {
        TerrainGrid terrain = createTerrain();

        terrain.setBuildable(2, 1, true);
        terrain.setElevation(11, 7, 2);

        Assertions.assertTrue(terrain.isBuildable(2, 1));
        Assertions.assertFalse(terrain.isBuildable(3, 1));
        Assertions.assertEquals(2, terrain.getElevation(11, 7));
        Assertions.assertEquals(0, terrain.getElevation(11, 8));
        Assertions.assertThrows(IllegalArgumentException.class, () -> terrain.setElevation(0, 0, TerrainLayer.MAXIMUM_VALUE + 1));
        Assertions.assertSame(terrain.getTileGrid(), terrain.getBuildability().getGrid());
        Assertions.assertSame(terrain.getWalkGrid(), terrain.getElevations().getGrid());
    }

    @Test
    void terrain_rejects_grids_of_different_world_planes() {
        SquareGridTopology tiles = new SquareGridTopology(TILE_SIZE, WIDTH, HEIGHT);

        Assertions.assertThrows(IllegalArgumentException.class, () -> new TerrainGrid(tiles, new SquareGridTopology(TILE_SIZE, WIDTH, HEIGHT + 1)));
    }
}
