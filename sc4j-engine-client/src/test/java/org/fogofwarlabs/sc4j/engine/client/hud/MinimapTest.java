package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.engine.client.SkirmishSessionScenario;
import org.fogofwarlabs.sc4j.engine.client.camera.Camera;
import org.fogofwarlabs.sc4j.engine.client.command.CommandTarget;
import org.fogofwarlabs.sc4j.engine.client.host.PointerClip;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.PointerButton;
import org.fogofwarlabs.sc4j.engine.client.input.PointerCapture;
import org.fogofwarlabs.sc4j.engine.client.projection.IsometricProjection;
import org.fogofwarlabs.sc4j.engine.client.projection.SquareProjection;
import org.fogofwarlabs.sc4j.engine.client.projection.WorldProjection;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.render.Texture;
import org.fogofwarlabs.sc4j.engine.client.render.image.ImageCanvas;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayer;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.client.world.layer.TerrainColors;
import org.fogofwarlabs.sc4j.engine.content.type.MovementLayer;
import org.fogofwarlabs.sc4j.engine.map.grid.GridTopology;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.terrain.GameTerrain;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Tests the minimap's mapping between its rectangle and the map in both engine projections, its camera press and drag, its camera outline, its
 * pings, its overlays and how its terrain image follows the terrain's changes.
 */
final class MinimapTest {
    private static final float MINIMAP_LEFT = 10;
    private static final float MINIMAP_TOP = 20;
    private static final float MINIMAP_SIZE = 128;
    private static final int ISOMETRIC_TILE_WIDTH = 64;
    private static final int ISOMETRIC_TILE_HEIGHT = 32;
    private static final int SCREEN_SIZE = 400;
    private static final float DELTA = 1;
    private static final int PING_X = 96;
    private static final int PING_Y = 160;
    private static final int PING_COLOR = 0x20C020FF;
    private static final @NotNull MinimapPingKind PING_KIND = MinimapPingKind.of("test", PING_COLOR);
    private static final int CANVAS_SIZE = 200;
    private static final float CAMERA_MARGIN = 100;
    private static final int OUTLINE_RIGHT_X_INDEX = 2;
    private static final int OUTLINE_BOTTOM_Y_INDEX = 5;

    /**
     * Draws through an image canvas, counts the textures it uploads and records the row ranges rewritten in the first one, the terrain image, and
     * the drawn outlines.
     */
    private static final class TextureRecorder {
        private final @NotNull ImageCanvas target;
        private final @NotNull Map<@NotNull Object, @NotNull Texture> textures;
        private final @NotNull List<int[]> writtenRows;
        private final @NotNull List<float @NotNull []> outlines;

        private int uploads;

        private final @NotNull Canvas canvas;

        private TextureRecorder(@NotNull ImageCanvas target) {
            this.target      = target;
            this.textures    = new IdentityHashMap<>();
            this.writtenRows = new ArrayList<>();
            this.outlines    = new ArrayList<>();

            this.uploads = 0;

            this.canvas = (Canvas) Proxy.newProxyInstance(Canvas.class.getClassLoader(), new Class<?>[]{Canvas.class},
                                                          (proxy, method, arguments) -> this.forward(method, arguments));
        }

        private @Nullable Object forward(@NotNull Method method, @Nullable Object @Nullable [] arguments) throws Throwable {
            if (arguments != null) {
                for (int index = 0; index < arguments.length; index++) {
                    Texture unwrapped = arguments[index] != null ? this.textures.get(arguments[index]) : null;

                    if (unwrapped != null) {
                        arguments[index] = unwrapped;
                    }
                }
            }

            if (method.getName().equals("drawRectangle") && arguments != null) {
                this.outlines.add(new float[]{(Float) arguments[0], (Float) arguments[1], (Float) arguments[2], (Float) arguments[3]});
            }

            Object result = invoke(method, this.target, arguments);

            if (!method.getName().equals("uploadTexture")) {
                return result;
            }

            Texture texture = (Texture) result;
            boolean terrain = this.uploads == 0;
            Object recording = Proxy.newProxyInstance(Texture.class.getClassLoader(), new Class<?>[]{Texture.class},
                                                      (proxy, textureMethod, values) -> this.forwardTexture(texture, terrain, textureMethod, values));

            this.uploads++;
            this.textures.put(recording, texture);

            return recording;
        }

        private @Nullable Object forwardTexture(@NotNull Texture texture, boolean terrain, @NotNull Method method,
                                                @Nullable Object @Nullable [] arguments) throws Throwable {
            if (terrain && method.getName().equals("writeArgbRows") && arguments != null) {
                this.writtenRows.add(new int[]{(Integer) arguments[0], (Integer) arguments[1]});
            }

            return invoke(method, texture, arguments);
        }
    }

    private static @Nullable Object invoke(@NotNull Method method, @NotNull Object target, @Nullable Object @Nullable [] arguments) throws Throwable {
        try {
            return method.invoke(target, arguments);
        } catch (InvocationTargetException exception) {
            throw exception.getCause();
        }
    }

    private static void draw(@NotNull Minimap minimap, @NotNull Canvas canvas) {
        canvas.begin(CANVAS_SIZE, CANVAS_SIZE);
        minimap.draw(canvas, Theme.EMPTY, 0, 0);
        canvas.end();
    }

    private static @NotNull Minimap createMinimap(@NotNull GameView view, @NotNull Camera camera) {
        Minimap minimap = new Minimap(view, camera, new TerrainColors(), new PointerCapture());

        camera.setScreenSize(SCREEN_SIZE, SCREEN_SIZE);
        minimap.setBounds(MINIMAP_LEFT, MINIMAP_TOP, MINIMAP_SIZE, MINIMAP_SIZE);

        return minimap;
    }

    private static @NotNull UiLayer host(@NotNull Widget widget, @NotNull Theme theme) {
        UiLayer layer = new UiLayer("hud", theme, false);

        layer.add(widget);

        return layer;
    }

    @Test
    void minimap_maps_its_rectangle_to_the_map_from_above() throws IOException {
        GameView view = new SkirmishSessionScenario().getView();
        Camera camera = new Camera(new SquareProjection(), view.getMapWidth(), view.getMapHeight());
        Minimap minimap = createMinimap(view, camera);
        CommandTarget center = minimap.pick(MINIMAP_LEFT + MINIMAP_SIZE / 2, MINIMAP_TOP + MINIMAP_SIZE / 2);

        Assertions.assertNotNull(center);
        Assertions.assertEquals(view.getMapWidth() / 2f, center.getX(), DELTA);
        Assertions.assertEquals(view.getMapHeight() / 2f, center.getY(), DELTA);
        Assertions.assertEquals(0, minimap.toWorldX(MINIMAP_LEFT, MINIMAP_TOP));
        Assertions.assertEquals(view.getMapWidth() - 1, minimap.toWorldX(MINIMAP_LEFT + MINIMAP_SIZE, MINIMAP_TOP));
        Assertions.assertEquals(view.getTerrain().getTileGrid().getColumnCount(),
                                new TerrainColors().getImageWidth(view.getTerrain(), camera.getProjection()), "one pixel per tile from above");
    }

    @Test
    void minimap_shows_the_isometric_diamond_and_moves_the_camera_there() throws IOException {
        GameView view = new SkirmishSessionScenario().getView();
        int tileSize = view.getTerrain().getTileGrid().getCellWidth();
        WorldProjection projection = new IsometricProjection(tileSize, ISOMETRIC_TILE_WIDTH, ISOMETRIC_TILE_HEIGHT);
        Camera camera = new Camera(projection, view.getMapWidth(), view.getMapHeight());
        Minimap minimap = createMinimap(view, camera);
        float top = minimap.getMapAreaTop();

        Assertions.assertEquals(0, minimap.toWorldX(MINIMAP_LEFT + MINIMAP_SIZE / 2, top), "the top corner is the world origin");
        Assertions.assertEquals(0, minimap.toWorldY(MINIMAP_LEFT + MINIMAP_SIZE / 2, top));
        Assertions.assertEquals(view.getMapWidth() / 2f, minimap.toWorldX(MINIMAP_LEFT + MINIMAP_SIZE / 2, MINIMAP_TOP + MINIMAP_SIZE / 2), DELTA);
        Assertions.assertEquals(view.getMapHeight() / 2f, minimap.toWorldY(MINIMAP_LEFT + MINIMAP_SIZE / 2, MINIMAP_TOP + MINIMAP_SIZE / 2),
                                DELTA);

        host(minimap, Theme.EMPTY).handleInput(
                InputEvent.createButtonPressed(PointerButton.LEFT, 0, MINIMAP_LEFT + MINIMAP_SIZE / 2, MINIMAP_TOP + MINIMAP_SIZE / 2, false)
        );

        Assertions.assertEquals(view.getMapWidth() / 2f, camera.toWorldX(SCREEN_SIZE / 2f, SCREEN_SIZE / 2f), DELTA);
        Assertions.assertEquals(view.getMapHeight() / 2f, camera.toWorldY(SCREEN_SIZE / 2f, SCREEN_SIZE / 2f), DELTA);
    }

    @Test
    void minimap_fills_its_map_area_at_the_aspect_of_the_projected_map_centered_in_its_rectangle() throws IOException {
        GameView view = new SkirmishSessionScenario().getView();
        int tileSize = view.getTerrain().getTileGrid().getCellWidth();
        WorldProjection projection = new IsometricProjection(tileSize, ISOMETRIC_TILE_WIDTH, ISOMETRIC_TILE_HEIGHT);
        Camera camera = new Camera(projection, view.getMapWidth(), view.getMapHeight());
        Minimap minimap = createMinimap(view, camera);
        float aspect = (camera.getBoundsRight() - camera.getBoundsLeft()) / (camera.getBoundsBottom() - camera.getBoundsTop());

        Assertions.assertTrue(aspect > 1, "the isometric map is wider than high");
        Assertions.assertEquals(MINIMAP_SIZE, minimap.getMapAreaWidth(), DELTA, "the map area takes the rectangle's width");
        Assertions.assertEquals(MINIMAP_SIZE / aspect, minimap.getMapAreaHeight(), DELTA);
        Assertions.assertEquals(MINIMAP_TOP + (MINIMAP_SIZE - minimap.getMapAreaHeight()) / 2, minimap.getMapAreaTop(), DELTA, "the area is centered");
    }

    @Test
    void minimap_converts_world_positions_to_its_map_area() throws IOException {
        GameView view = new SkirmishSessionScenario().getView();
        Minimap minimap = createMinimap(view, new Camera(new SquareProjection(), view.getMapWidth(), view.getMapHeight()));
        float[] corners = new float[WorldProjection.OUTLINE_LENGTH];

        minimap.outlineOnMinimap(0, 0, view.getMapWidth(), view.getMapHeight(), corners);

        Assertions.assertEquals(minimap.getMapAreaLeft(), minimap.worldToMinimapX(0, 0), DELTA);
        Assertions.assertEquals(minimap.getMapAreaTop(), minimap.worldToMinimapY(0, 0), DELTA);
        Assertions.assertEquals(minimap.getMapAreaLeft() + minimap.getMapAreaWidth(), minimap.worldToMinimapX(view.getMapWidth(), 0), DELTA);
        Assertions.assertEquals(minimap.getMapAreaTop() + minimap.getMapAreaHeight(), minimap.worldToMinimapY(0, view.getMapHeight()), DELTA);
        Assertions.assertEquals(minimap.worldToMinimapX(view.getMapWidth(), view.getMapHeight()), corners[OUTLINE_RIGHT_X_INDEX], DELTA,
                                "the outline of the whole map spans the map area");
        Assertions.assertEquals(minimap.worldToMinimapY(view.getMapWidth(), view.getMapHeight()), corners[OUTLINE_BOTTOM_Y_INDEX], DELTA);
        Assertions.assertEquals(PING_X, minimap.toWorldX(minimap.worldToMinimapX(PING_X, PING_Y), minimap.worldToMinimapY(PING_X, PING_Y)),
                                DELTA, "the conversion back to the world gives the position again");
    }

    @Test
    void minimap_keeps_the_camera_outline_in_its_map_area() throws IOException {
        GameView view = new SkirmishSessionScenario().getView();
        Camera camera = new Camera(new SquareProjection(), view.getMapWidth(), view.getMapHeight());
        Minimap minimap = createMinimap(view, camera);

        camera.setMargins(CAMERA_MARGIN, CAMERA_MARGIN, CAMERA_MARGIN, CAMERA_MARGIN);
        camera.moveTo(-CAMERA_MARGIN, -CAMERA_MARGIN);

        try (ImageCanvas target = new ImageCanvas(CANVAS_SIZE, CANVAS_SIZE)) {
            TextureRecorder recorder = new TextureRecorder(target);

            draw(minimap, recorder.canvas);

            float shownRight = minimap.worldToMinimapX(camera.getShownX() + camera.getShownWidth(), 0);
            float shownBottom = minimap.worldToMinimapY(0, camera.getShownY() + camera.getShownHeight());

            Assertions.assertTrue(camera.getShownX() < 0 && camera.getShownY() < 0, "the camera shows its margins");
            Assertions.assertArrayEquals(new float[]{minimap.getMapAreaLeft(), minimap.getMapAreaTop(),
                                                     shownRight - minimap.getMapAreaLeft(), shownBottom - minimap.getMapAreaTop()},
                                         recorder.outlines.getFirst(), DELTA);
        } finally {
            minimap.close();
        }
    }

    @Test
    void minimap_drag_keeps_the_pointer_in_the_map_area_and_ends_when_the_minimap_closes() throws IOException {
        GameView view = new SkirmishSessionScenario().getView();
        int tileSize = view.getTerrain().getTileGrid().getCellWidth();
        WorldProjection projection = new IsometricProjection(tileSize, ISOMETRIC_TILE_WIDTH, ISOMETRIC_TILE_HEIGHT);
        PointerCapture capture = new PointerCapture();
        Minimap minimap = new Minimap(view, new Camera(projection, view.getMapWidth(), view.getMapHeight()), new TerrainColors(), capture);

        minimap.setBounds(MINIMAP_LEFT, MINIMAP_TOP, MINIMAP_SIZE, MINIMAP_SIZE);
        host(minimap, Theme.EMPTY).handleInput(
                InputEvent.createButtonPressed(PointerButton.LEFT, 0, MINIMAP_LEFT + MINIMAP_SIZE / 2, MINIMAP_TOP + MINIMAP_SIZE / 2, false)
        );

        PointerClip clip = capture.findClip();

        Assertions.assertTrue(minimap.isDragging());
        Assertions.assertNotNull(clip);
        Assertions.assertEquals(minimap.getMapAreaTop(), clip.getTop(), "the bars beside the map area are outside");
        Assertions.assertEquals(minimap.getMapAreaLeft() + minimap.getMapAreaWidth(), clip.getRight());
        Assertions.assertEquals(minimap.getMapAreaTop() + minimap.getMapAreaHeight(), clip.getBottom());

        minimap.close();

        Assertions.assertFalse(capture.isCaptured());
    }

    @Test
    void minimap_draws_its_overlays_until_they_are_removed() throws IOException {
        GameView view = new SkirmishSessionScenario().getView();
        Minimap minimap = createMinimap(view, new Camera(new SquareProjection(), view.getMapWidth(), view.getMapHeight()));
        List<Minimap> drawn = new ArrayList<>();
        MinimapOverlay overlay = (canvas, theme, shown) -> drawn.add(shown);

        try (ImageCanvas canvas = new ImageCanvas(CANVAS_SIZE, CANVAS_SIZE)) {
            minimap.addOverlay(overlay);
            draw(minimap, canvas);

            Assertions.assertEquals(List.of(minimap), drawn, "the overlay draws on the minimap");
            Assertions.assertTrue(minimap.removeOverlay(overlay));
            Assertions.assertFalse(minimap.removeOverlay(overlay), "a removed overlay is gone");

            draw(minimap, canvas);

            Assertions.assertEquals(1, drawn.size(), "a removed overlay draws no more");
        } finally {
            minimap.close();
        }
    }

    @Test
    void minimap_rewrites_only_the_rows_of_changed_tiles_in_its_terrain_image() throws IOException {
        GameView view = new SkirmishSessionScenario().getView();
        GameTerrain terrain = view.getTerrain();
        GridTopology tiles = terrain.getTileGrid();
        GridTopology walkCells = terrain.getWalkGrid();
        Minimap minimap = createMinimap(view, new Camera(new SquareProjection(), view.getMapWidth(), view.getMapHeight()));
        int centerX = tiles.getCenterX(tiles.getColumnCount() / 2, tiles.getRowCount() / 2);
        int centerY = tiles.getCenterY(tiles.getColumnCount() / 2, tiles.getRowCount() / 2);
        int walkX = walkCells.findColumn(centerX, centerY);
        int walkY = walkCells.findRow(centerX, centerY);

        try (ImageCanvas target = new ImageCanvas(CANVAS_SIZE, CANVAS_SIZE)) {
            TextureRecorder recorder = new TextureRecorder(target);

            draw(minimap, recorder.canvas);

            int uploads = recorder.uploads;

            terrain.setPassable(MovementLayer.GROUND, walkX, walkY, !terrain.isPassable(MovementLayer.GROUND, walkX, walkY));
            draw(minimap, recorder.canvas);

            Assertions.assertEquals(uploads, recorder.uploads, "a terrain change uploads no new image");
            Assertions.assertEquals(1, recorder.writtenRows.size(), "the changed rows are written once");

            int[] rows = recorder.writtenRows.getFirst();

            Assertions.assertTrue(rows[0] <= rows[1]);
            Assertions.assertTrue(rows[1] - rows[0] + 1 < minimap.getMapAreaHeight(), "only the rows of the changed tile are written");

            draw(minimap, recorder.canvas);

            Assertions.assertEquals(1, recorder.writtenRows.size(), "a frame without change writes nothing");
        } finally {
            minimap.close();
        }
    }

    @Test
    void update_should_move_pings_on_by_the_frame_interval() throws IOException {
        GameView view = new SkirmishSessionScenario().getView();
        Minimap minimap = createMinimap(view, new Camera(new SquareProjection(), view.getMapWidth(), view.getMapHeight()));

        minimap.addPing(PING_X, PING_Y, PING_KIND);
        minimap.update(Minimap.DEFAULT_PING_FRAME_INTERVAL - 1);

        Assertions.assertEquals(0, minimap.getPings().getFrame(0));
        Assertions.assertEquals(PING_X, minimap.getPings().getX(0));
        Assertions.assertSame(PING_KIND, minimap.getPings().findKind(0), "the ping keeps its kind");

        minimap.update(1);

        Assertions.assertEquals(1, minimap.getPings().getFrame(0));

        Player pinging = new Player(1);

        minimap.addPing(PING_X, PING_Y, pinging);

        Assertions.assertSame(pinging, minimap.getPings().findPlayer(1), "a player's ping shows the player's colour");
        Assertions.assertNull(minimap.getPings().findKind(1));
        Assertions.assertNull(minimap.getPings().findPlayer(0));

        minimap.update(Minimap.DEFAULT_PING_FRAME_INTERVAL * Minimap.DEFAULT_PING_FRAMES);

        Assertions.assertFalse(minimap.getPings().isAnyActive(), "the ping ends after its frames");
        Assertions.assertInstanceOf(StandardMinimapStyle.class, Theme.EMPTY.get(HudStyles.MINIMAP));
    }
}
