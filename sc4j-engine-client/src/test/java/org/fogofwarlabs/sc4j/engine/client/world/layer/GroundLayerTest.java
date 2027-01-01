package org.fogofwarlabs.sc4j.engine.client.world.layer;

import org.fogofwarlabs.sc4j.engine.client.SkirmishSessionScenario;
import org.fogofwarlabs.sc4j.engine.client.projection.SquareProjection;
import org.fogofwarlabs.sc4j.engine.client.render.image.ImageCanvas;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.content.type.MovementLayer;
import org.fogofwarlabs.sc4j.engine.map.grid.GridTopology;
import org.fogofwarlabs.sc4j.engine.terrain.GameTerrain;
import org.fogofwarlabs.sc4j.engine.terrain.TerrainLayerKey;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

/**
 * Tests that {@link GroundLayer} colours the tiles from the game's terrain, colours a tile again after the elevation at its center changes and
 * takes the colours and layers of a game's own {@link TerrainColors}.
 */
final class GroundLayerTest {
    private static final int CANVAS_SIZE = 8;

    private static final int HIGH_GROUND = 1;
    private static final int MARKED_TILE = 1;
    private static final int MARKED_COLOR = 0xFFFF0000;
    private static final int MARKED_DRAW_COLOR = 0xFF0000FF;

    /**
     * Colours the tiles whose tile layer value is {@link #MARKED_TILE} in {@link #MARKED_COLOR} and the others as the engine default does.
     */
    private static final class MarkedTileColors extends TerrainColors {
        /**
         * Returns the layers of a terrain the colours are computed from.
         *
         * @param terrain the terrain
         * @return the keys of the layers
         */
        @Override
        public @NotNull List<@NotNull TerrainLayerKey> getColorLayers(@NotNull GameTerrain terrain) {
            return List.of(TerrainLayerKey.TILE);
        }

        /**
         * Returns the colour of one tile.
         *
         * @param terrain the terrain
         * @param tileX   the horizontal tile
         * @param tileY   the vertical tile
         * @return the colour, packed {@code 0xAARRGGBB}
         */
        @Override
        public int getColor(@NotNull GameTerrain terrain, int tileX, int tileY) {
            return terrain.get(TerrainLayerKey.TILE, tileX, tileY) == MARKED_TILE ? MARKED_COLOR : super.getColor(terrain, tileX, tileY);
        }
    }


    @Test
    void the_layer_colours_follow_the_elevations_of_the_game_terrain() throws IOException {
        GameView view = new SkirmishSessionScenario().getView();
        GameTerrain terrain = view.getTerrain();
        TerrainColors colors = new TerrainColors();

        try (GroundLayer layer = new GroundLayer(new ImageCanvas(CANVAS_SIZE, CANVAS_SIZE), view, colors)) {
            GridTopology tiles = terrain.getTileGrid();
            GridTopology walkCells = terrain.getWalkGrid();
            int centerX = tiles.getCenterX(1, 1);
            int centerY = tiles.getCenterY(1, 1);
            int ground = layer.getDrawColor(1, 1);

            Assertions.assertEquals(colors.getDrawColor(terrain, 1, 1), ground);
            Assertions.assertEquals(List.of(TerrainLayerKey.ELEVATION, terrain.getMapTerrain().findPassabilityKey(MovementLayer.GROUND)),
                                    colors.getColorLayers(terrain));

            terrain.setElevation(walkCells.findColumn(centerX, centerY), walkCells.findRow(centerX, centerY), HIGH_GROUND);

            Assertions.assertNotEquals(ground, layer.getDrawColor(1, 1), "the elevation the game set");
            Assertions.assertEquals(colors.getDrawColor(terrain, 1, 1), layer.getDrawColor(1, 1));
            Assertions.assertEquals(ground, layer.getDrawColor(2, 1));
        }
    }

    @Test
    void a_game_colours_its_terrain_with_its_own_colours_and_layers() throws IOException {
        GameView view = new SkirmishSessionScenario().getView();
        GameTerrain terrain = view.getTerrain();
        TerrainColors colors = new MarkedTileColors();

        try (GroundLayer layer = new GroundLayer(new ImageCanvas(CANVAS_SIZE, CANVAS_SIZE), view, colors)) {
            int ground = layer.getDrawColor(1, 1);

            terrain.set(TerrainLayerKey.TILE, 1, 1, MARKED_TILE);

            int[] image = colors.createImage(terrain, new SquareProjection());

            Assertions.assertEquals(MARKED_DRAW_COLOR, layer.getDrawColor(1, 1), "the colour of the game's own layer");
            Assertions.assertEquals(ground, layer.getDrawColor(2, 1));
            Assertions.assertEquals(MARKED_COLOR, image[terrain.getTileGrid().getColumnCount() + 1], "the terrain image takes the same colour");
        }
    }
}
