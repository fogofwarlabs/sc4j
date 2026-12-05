package org.fogofwarlabs.sc4j.engine.client.world.layer;

import org.fogofwarlabs.sc4j.engine.client.SkirmishSessionScenario;
import org.fogofwarlabs.sc4j.engine.client.display.DetailSet;
import org.fogofwarlabs.sc4j.engine.client.render.image.ImageCanvas;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.resource.graphics.PixelLayer;
import org.fogofwarlabs.sc4j.engine.resource.graphics.TileGraphics;
import org.fogofwarlabs.sc4j.engine.resource.graphics.TileShape;
import org.fogofwarlabs.sc4j.engine.resource.graphics.TilesetLegend;
import org.fogofwarlabs.sc4j.engine.terrain.TerrainLayerKey;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Map;

/**
 * Tests that the tileset layer selects the tile pictures by the tile layer of the game's terrain, the tile codes of the map before a change,
 * and selects the picture of a tile again when the game changes its code.
 */
final class TilesetLayerTest {
    private static final int TILE_SIZE = 2;
    private static final int TILE_COUNT = 4;
    private static final int CANVAS_SIZE = 8;

    private static final int GROUND_TILE = 2;
    private static final int WALL_TILE = 3;
    private static final char GROUND_CODE = '.';
    private static final char WALL_CODE = '#';

    @Test
    void the_layer_selects_the_pictures_of_the_tile_codes_of_the_game_terrain() throws IOException {
        GameView view = new SkirmishSessionScenario().getView();
        PixelLayer pixels = PixelLayer.ofRgba(new int[TILE_COUNT * TILE_SIZE * TILE_SIZE]);
        TileGraphics graphics = new TileGraphics(TILE_SIZE, TILE_SIZE, TileShape.SQUARE, pixels);
        TilesetLegend legend = new TilesetLegend(Map.of(GROUND_CODE, new int[]{GROUND_TILE}, WALL_CODE, new int[]{WALL_TILE}));

        try (TilesetLayer layer = new TilesetLayer(new ImageCanvas(CANVAS_SIZE, CANVAS_SIZE), view, DetailSet.of(graphics), legend)) {
            Assertions.assertEquals(GROUND_TILE, layer.getTile(1, 1), "the map's tile code");
            Assertions.assertEquals(TilesetLayer.NO_TILE, layer.getTile(0, 0), "a code the legend does not know");

            view.getTerrain().set(TerrainLayerKey.TILE, 1, 1, WALL_CODE);

            Assertions.assertEquals(WALL_TILE, layer.getTile(1, 1), "the code the game set");
            Assertions.assertEquals(GROUND_TILE, layer.getTile(2, 1));
        }
    }
}
