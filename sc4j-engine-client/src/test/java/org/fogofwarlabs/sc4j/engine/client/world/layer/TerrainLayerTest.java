package org.fogofwarlabs.sc4j.engine.client.world.layer;

import org.fogofwarlabs.sc4j.engine.client.SkirmishSessionScenario;
import org.fogofwarlabs.sc4j.engine.client.render.image.ImageCanvas;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.content.type.MovementLayer;
import org.fogofwarlabs.sc4j.engine.map.grid.GridTopology;
import org.fogofwarlabs.sc4j.engine.terrain.GameTerrain;
import org.fogofwarlabs.sc4j.engine.terrain.TerrainLayerKey;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

/**
 * Tests that the colour terrain layer colours the tiles from the game's terrain, the map's terrain before a change, and colours a tile again
 * when the game changes the elevation of the walk cell at its centre.
 */
final class TerrainLayerTest {
    private static final int CANVAS_SIZE = 8;

    private static final int HIGH_GROUND = 1;

    @Test
    void the_layer_colours_follow_the_elevations_of_the_game_terrain() throws IOException {
        GameView view = new SkirmishSessionScenario().getView();
        GameTerrain terrain = view.getTerrain();
        TerrainColors colors = new TerrainColors();

        try (TerrainLayer layer = new TerrainLayer(new ImageCanvas(CANVAS_SIZE, CANVAS_SIZE), view, colors)) {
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
}
