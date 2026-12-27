package org.fogofwarlabs.sc4j.engine.client.world.layer;

import org.fogofwarlabs.sc4j.engine.client.SkirmishSessionScenario;
import org.fogofwarlabs.sc4j.engine.client.camera.ViewTransform;
import org.fogofwarlabs.sc4j.engine.client.display.DetailSet;
import org.fogofwarlabs.sc4j.engine.client.projection.IsometricProjection;
import org.fogofwarlabs.sc4j.engine.client.projection.SquareProjection;
import org.fogofwarlabs.sc4j.engine.client.projection.WorldProjection;
import org.fogofwarlabs.sc4j.engine.client.render.*;
import org.fogofwarlabs.sc4j.engine.client.render.image.ImageCanvas;
import org.fogofwarlabs.sc4j.engine.client.render.image.ImageGraphicsDevice;
import org.fogofwarlabs.sc4j.engine.client.render.residency.ResidentEntry;
import org.fogofwarlabs.sc4j.engine.client.render.residency.ResidentResource;
import org.fogofwarlabs.sc4j.engine.client.render.upload.TileTextures;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentRegistry;
import org.fogofwarlabs.sc4j.engine.map.MapModel;
import org.fogofwarlabs.sc4j.engine.map.format.json.JsonMapLoader;
import org.fogofwarlabs.sc4j.engine.map.grid.GridTopology;
import org.fogofwarlabs.sc4j.engine.map.grid.IsometricGridTopology;
import org.fogofwarlabs.sc4j.engine.resource.graphics.PixelStorage;
import org.fogofwarlabs.sc4j.engine.resource.graphics.TileGraphics;
import org.fogofwarlabs.sc4j.engine.resource.graphics.TileShape;
import org.fogofwarlabs.sc4j.engine.terrain.GameTerrain;
import org.fogofwarlabs.sc4j.engine.terrain.TerrainGrid;
import org.fogofwarlabs.sc4j.engine.terrain.TerrainLayerKey;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Tests that {@link TilesetLayer} draws the final tiles of the terrain's tile layer, reads a tile again after the game changed it, draws each tile
 * as the layer of its picture in the tile arrays of the pool, draws diamond tiles into the boxes of the diamonds on isometric maps and
 * transforms square tiles to fill the diamonds.
 */
final class TilesetLayerTest {
    private static final int TILE_SIZE = 2;
    private static final int TILE_COUNT = 4;
    private static final int CANVAS_SIZE = 8;
    private static final int VIEWPORT_SIZE = 0x1000;

    private static final int GROUND_TILE = 2;
    private static final int WALL_TILE = 3;

    /**
     * A map whose final tiles are {@link #GROUND_TILE} and {@link #WALL_TILE}.
     */
    private static final @NotNull String TILED_MAP = """
                                                     {"format": "sc4j-map", "version": 1, "name": "tiled", "tileset": "meadow",
                                                      "grid": {"shape": "square", "cellWidth": 32, "cellHeight": 32, "columns": 2, "rows": 1,
                                                               "walkDivisions": 1},
                                                      "neutralSlot": 0,
                                                      "terrain": {"legend": {".": {}, "#": {}}, "rows": [".#"], "tiles": ["2 3"]}}
                                                     """;

    private static final int DIAMOND_WIDTH = 64;
    private static final int DIAMOND_HEIGHT = 32;
    private static final int DIAMOND_COLUMNS = 3;
    private static final int DIAMOND_ROWS = 2;
    private static final int WALK_DIVISIONS = 2;
    private static final int HALF_DIVISOR = 2;
    private static final float DELTA = 1e-3f;

    /**
     * The index of the layer argument of {@link Canvas#drawTextureLayer}.
     */
    private static final int LAYER_ARGUMENT = 1;
    /**
     * The index of the x argument of {@link Canvas#drawTextureLayer}, followed by the y, the width and the height.
     */
    private static final int BOX_ARGUMENT = 2;
    /**
     * The argument count of the {@link Canvas#drawTextureLayer} form with texture coordinates.
     */
    private static final int PART_ARGUMENTS = 11;

    private static @NotNull TileGraphics createGraphics(@NotNull TileShape shape) {
        PixelStorage pixels = PixelStorage.ofRgba(TILE_SIZE, TILE_COUNT * TILE_SIZE, new int[TILE_COUNT * TILE_SIZE * TILE_SIZE]);

        return new TileGraphics(TILE_SIZE, TILE_SIZE, shape, pixels);
    }

    /**
     * Creates a canvas of one pixel per unit that records the drawn texture array layers.
     *
     * @param layers the drawn layers
     * @param boxes  the x, y, width and height of each drawn layer
     * @return the created {@link Canvas} instance
     */
    private static @NotNull Canvas createLayerCanvas(@NotNull Set<@NotNull Integer> layers, @NotNull List<float @NotNull []> boxes) {
        return createLayerCanvas(layers, boxes, new ArrayList<>());
    }

    /**
     * Creates a canvas of one pixel per unit that records the drawn texture array layers and the transforms.
     *
     * @param layers     the drawn layers
     * @param boxes      the x, y, width and height of each drawn layer
     * @param transforms the transforms, one for each that was still set at a drawn layer
     * @return the created {@link Canvas} instance
     */
    private static @NotNull Canvas createLayerCanvas(@NotNull Set<@NotNull Integer> layers, @NotNull List<float @NotNull []> boxes,
                                                     @NotNull List<@NotNull Affine2> transforms) {
        List<Affine2> pending = new ArrayList<>();
        CanvasState state = pending::clear;

        return (Canvas) Proxy.newProxyInstance(Canvas.class.getClassLoader(), new Class<?>[]{Canvas.class}, (proxy, method, arguments) -> {
            if (method.getName().equals("drawTextureLayer") && arguments.length == PART_ARGUMENTS) {
                layers.add((Integer) arguments[LAYER_ARGUMENT]);
                boxes.add(new float[]{(Float) arguments[BOX_ARGUMENT], (Float) arguments[BOX_ARGUMENT + 1], (Float) arguments[BOX_ARGUMENT + 2],
                                      (Float) arguments[BOX_ARGUMENT + 3]});
                transforms.addAll(pending);

                return null;
            }

            if (method.getName().equals("save")) {
                return state;
            }

            if (method.getName().equals("transform")) {
                pending.add(new Affine2((Affine2) arguments[0]));

                return null;
            }

            if (method.isDefault()) {
                return InvocationHandler.invokeDefault(proxy, method, arguments);
            }

            return null;
        });
    }

    /**
     * Creates a view whose terrain is a map of diamond cells with a tile layer.
     *
     * @return the created {@link GameView} instance
     */
    private static @NotNull GameView createDiamondView() {
        IsometricGridTopology tiles = new IsometricGridTopology(DIAMOND_WIDTH, DIAMOND_HEIGHT, DIAMOND_COLUMNS, DIAMOND_ROWS);
        TerrainGrid map = new TerrainGrid(tiles, tiles.subdivide(WALK_DIVISIONS));

        map.seal();

        return createView(new GameTerrain(map));
    }

    /**
     * Creates a view that answers only its terrain.
     *
     * @param terrain the terrain
     * @return the created {@link GameView} instance
     */
    private static @NotNull GameView createView(@NotNull GameTerrain terrain) {
        return (GameView) Proxy.newProxyInstance(GameView.class.getClassLoader(), new Class<?>[]{GameView.class},
                                                 (proxy, method, arguments) -> method.getName().equals("getTerrain") ? terrain : null);
    }

    /**
     * Draws every cell of a view's terrain once in a viewport that shows the whole map.
     *
     * @param view       the view
     * @param projection the projection of the viewport
     * @param boxes      the x, y, width and height of each drawn tile
     */
    private static void drawWholeMap(@NotNull GameView view, @NotNull WorldProjection projection, @NotNull List<float @NotNull []> boxes) {
        drawWholeMap(view, projection, TileShape.DIAMOND, createLayerCanvas(new HashSet<>(), boxes));
    }

    /**
     * Draws every cell of a view's terrain once in a viewport that shows the whole map.
     *
     * @param view       the view
     * @param projection the projection of the viewport
     * @param shape      the shape of the tile pictures
     * @param canvas     the canvas
     */
    private static void drawWholeMap(@NotNull GameView view, @NotNull WorldProjection projection, @NotNull TileShape shape, @NotNull Canvas canvas) {
        GridTopology grid = view.getTerrain().getTileGrid();
        ViewTransform viewport = new ViewTransform(projection);

        viewport.set(VIEWPORT_SIZE, VIEWPORT_SIZE, projection.getProjectedLeft(grid.getWorldWidth(), grid.getWorldHeight()),
                     projection.getProjectedTop(grid.getWorldWidth(), grid.getWorldHeight()), 1);

        try (CanvasPoolScenario residency = new CanvasPoolScenario(new ImageGraphicsDevice(1, 1));
             TilesetLayer layer = new TilesetLayer(canvas, view, DetailSet.of(createGraphics(shape)), TerrainLayerKey.TILE, residency.getPool())) {
            view.getTerrain().fillLayer(TerrainLayerKey.TILE, GROUND_TILE);
            layer.draw(viewport);
        }
    }


    @Test
    void the_layer_shows_the_final_tiles_of_the_tile_layer() throws IOException {
        GameView view = new SkirmishSessionScenario().getView();
        DetailSet<TileGraphics> graphics = DetailSet.of(createGraphics(TileShape.SQUARE));

        try (CanvasPoolScenario residency = new CanvasPoolScenario(new ImageGraphicsDevice(1, 1));
             TilesetLayer layer = new TilesetLayer(new ImageCanvas(CANVAS_SIZE, CANVAS_SIZE), view, graphics, TerrainLayerKey.TILE,
                                                   residency.getPool())) {
            view.getTerrain().set(TerrainLayerKey.TILE, 1, 1, GROUND_TILE);
            view.getTerrain().set(TerrainLayerKey.TILE, 0, 0, TILE_COUNT);

            Assertions.assertEquals(GROUND_TILE, layer.getTile(1, 1), "the final tile of the cell");
            Assertions.assertEquals(TilesetLayer.NO_TILE, layer.getTile(0, 0), "a tile past the last picture");

            view.getTerrain().set(TerrainLayerKey.TILE, 1, 1, WALL_TILE);

            Assertions.assertEquals(WALL_TILE, layer.getTile(1, 1), "the tile the game set");

            Assertions.assertThrows(IllegalArgumentException.class,
                                    () -> new TilesetLayer(new ImageCanvas(CANVAS_SIZE, CANVAS_SIZE), view, graphics, TerrainLayerKey.ELEVATION,
                                                           residency.getPool()),
                                    "a layer over the walk cells");
        }
    }

    @Test
    void the_layer_shows_the_final_tiles_stored_in_a_map_file() throws IOException {
        MapModel map = new JsonMapLoader(new ContentRegistry()).read(TILED_MAP.getBytes(StandardCharsets.UTF_8), "tiled.json");
        GameView view = createView(new GameTerrain(map.getTerrain()));

        try (CanvasPoolScenario residency = new CanvasPoolScenario(new ImageGraphicsDevice(1, 1));
             TilesetLayer layer = new TilesetLayer(new ImageCanvas(CANVAS_SIZE, CANVAS_SIZE), view, DetailSet.of(createGraphics(TileShape.SQUARE)),
                                                   TerrainLayerKey.FINAL_TILE, residency.getPool())) {
            Assertions.assertEquals(GROUND_TILE, layer.getTile(0, 0));
            Assertions.assertEquals(WALL_TILE, layer.getTile(1, 0));

            view.getTerrain().set(TerrainLayerKey.FINAL_TILE, 1, 0, GROUND_TILE);

            Assertions.assertEquals(GROUND_TILE, layer.getTile(1, 0), "the final tile the game set");
        }
    }

    @Test
    void the_layer_draws_each_tile_as_the_array_layer_of_its_picture() throws IOException {
        GameView view = new SkirmishSessionScenario().getView();
        ViewTransform viewport = new ViewTransform(new SquareProjection());
        Set<Integer> layers = new HashSet<>();

        viewport.set(VIEWPORT_SIZE, VIEWPORT_SIZE, 0, 0, 1);

        try (CanvasPoolScenario residency = new CanvasPoolScenario(new ImageGraphicsDevice(1, 1));
             TilesetLayer layer = new TilesetLayer(createLayerCanvas(layers, new ArrayList<>()), view, DetailSet.of(createGraphics(TileShape.SQUARE)),
                                                   TerrainLayerKey.TILE, residency.getPool())) {
            view.getTerrain().fillLayer(TerrainLayerKey.TILE, GROUND_TILE);
            layer.draw(viewport);

            Assertions.assertEquals(Set.of(GROUND_TILE), layers, "the ground tiles of the map");

            layers.clear();
            view.getTerrain().set(TerrainLayerKey.TILE, 1, 1, WALL_TILE);
            layer.draw(viewport);

            Assertions.assertEquals(Set.of(GROUND_TILE, WALL_TILE), layers, "the tile the game set draws its own layer");
        }
    }

    @Test
    void the_tile_arrays_have_the_sampling_of_the_layer() throws IOException {
        GameView view = new SkirmishSessionScenario().getView();
        DetailSet<TileGraphics> graphics = DetailSet.of(createGraphics(TileShape.SQUARE));
        ViewTransform viewport = new ViewTransform(new SquareProjection());
        ImageCanvas canvas = new ImageCanvas(CANVAS_SIZE, CANVAS_SIZE);

        viewport.set(CANVAS_SIZE, CANVAS_SIZE, 0, 0, 1);

        for (TextureSampling sampling : List.of(TextureSampling.PICTURE, TextureSampling.LINEAR)) {
            try (CanvasPoolScenario residency = new CanvasPoolScenario(new ImageGraphicsDevice(1, 1));
                 TilesetLayer layer = new TilesetLayer(canvas, view, graphics, TerrainLayerKey.TILE, residency.getPool(), sampling)) {
                layer.draw(viewport);

                for (ResidentEntry entry : residency.getPool().getEntries()) {
                    TileTextures textures = Assertions.assertInstanceOf(TileTextures.class, ((ResidentResource<?>) entry).acquire());

                    Assertions.assertEquals(sampling, textures.getTileArray(GROUND_TILE).getSampling());
                }
            }
        }
    }

    @Test
    void diamond_cells_draw_their_tiles_into_the_boxes_of_the_diamonds() {
        GameView view = createDiamondView();
        GridTopology grid = view.getTerrain().getTileGrid();
        List<float[]> boxes = new ArrayList<>();
        Set<String> expected = new HashSet<>();
        Set<String> drawn = new HashSet<>();

        drawWholeMap(view, new SquareProjection(), boxes);

        for (int row = 0; row < grid.getRowCount(); row++) {
            for (int column = 0; column < grid.getColumnCount(); column++) {
                int left = grid.getCenterX(column, row) - DIAMOND_WIDTH / HALF_DIVISOR;
                int top = grid.getCenterY(column, row) - DIAMOND_HEIGHT / HALF_DIVISOR;

                expected.add(left + " " + top);
            }
        }

        for (float[] box : boxes) {
            Assertions.assertEquals(DIAMOND_WIDTH, box[2], "the width of a diamond");
            Assertions.assertEquals(DIAMOND_HEIGHT, box[3], "the height of a diamond");

            drawn.add((int) box[0] + " " + (int) box[1]);
        }

        Assertions.assertEquals(expected, drawn, "every cell once, at the box of its diamond");
        Assertions.assertEquals(grid.getColumnCount() * grid.getRowCount(), boxes.size());
    }

    @Test
    void square_cells_in_an_isometric_projection_draw_their_tiles_into_the_boxes_of_the_diamonds() throws IOException {
        GameView view = new SkirmishSessionScenario().getView();
        GridTopology grid = view.getTerrain().getTileGrid();
        List<float[]> boxes = new ArrayList<>();

        drawWholeMap(view, new IsometricProjection(grid.getCellWidth(), DIAMOND_WIDTH, DIAMOND_HEIGHT), boxes);

        Assertions.assertEquals(grid.getColumnCount() * grid.getRowCount(), boxes.size(), "every cell once");

        for (float[] box : boxes) {
            Assertions.assertEquals(DIAMOND_WIDTH, box[2], DELTA, "the width of a diamond");
            Assertions.assertEquals(DIAMOND_HEIGHT, box[3], DELTA, "the height of a diamond");
        }
    }

    @Test
    void square_tiles_in_an_isometric_projection_are_transformed_to_fill_the_diamonds() throws IOException {
        GameView view = new SkirmishSessionScenario().getView();
        GridTopology grid = view.getTerrain().getTileGrid();
        List<float[]> boxes = new ArrayList<>();
        List<Affine2> transforms = new ArrayList<>();
        Set<String> tops = new HashSet<>();

        drawWholeMap(view, new IsometricProjection(grid.getCellWidth(), DIAMOND_WIDTH, DIAMOND_HEIGHT), TileShape.SQUARE,
                     createLayerCanvas(new HashSet<>(), boxes, transforms));

        Assertions.assertEquals(grid.getColumnCount() * grid.getRowCount(), boxes.size(), "every cell once");
        Assertions.assertEquals(boxes.size(), transforms.size(), "one transform for each tile");

        for (int index = 0; index < boxes.size(); index++) {
            Affine2 transform = transforms.get(index);
            float topX = transform.transformX(0, 0);
            float topY = transform.transformY(0, 0);

            Assertions.assertArrayEquals(new float[]{0, 0, TILE_SIZE, TILE_SIZE}, boxes.get(index), "the picture at its own size");
            Assertions.assertEquals(topX + DIAMOND_WIDTH / HALF_DIVISOR, transform.transformX(TILE_SIZE, 0), DELTA, "the right corner");
            Assertions.assertEquals(topY + DIAMOND_HEIGHT / HALF_DIVISOR, transform.transformY(TILE_SIZE, 0), DELTA, "the right corner");
            Assertions.assertEquals(topX - DIAMOND_WIDTH / HALF_DIVISOR, transform.transformX(0, TILE_SIZE), DELTA, "the left corner");
            Assertions.assertEquals(topY + DIAMOND_HEIGHT / HALF_DIVISOR, transform.transformY(0, TILE_SIZE), DELTA, "the left corner");

            tops.add(Math.round(topX) + " " + Math.round(topY));
        }

        Assertions.assertEquals(boxes.size(), tops.size(), "every diamond once");
    }

    @Test
    void tiles_drawn_into_boxes_are_not_transformed() throws IOException {
        GameView view = new SkirmishSessionScenario().getView();
        int cellWidth = view.getTerrain().getTileGrid().getCellWidth();
        List<Affine2> transforms = new ArrayList<>();
        Canvas canvas = createLayerCanvas(new HashSet<>(), new ArrayList<>(), transforms);

        drawWholeMap(view, new SquareProjection(), TileShape.SQUARE, canvas);
        drawWholeMap(view, new IsometricProjection(cellWidth, DIAMOND_WIDTH, DIAMOND_HEIGHT), TileShape.DIAMOND, canvas);

        Assertions.assertTrue(transforms.isEmpty());
    }
}
