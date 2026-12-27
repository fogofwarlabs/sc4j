package org.fogofwarlabs.sc4j.engine.client.world.layer;

import org.fogofwarlabs.sc4j.engine.client.SkirmishSessionScenario;
import org.fogofwarlabs.sc4j.engine.client.camera.ViewTransform;
import org.fogofwarlabs.sc4j.engine.client.projection.SquareProjection;
import org.fogofwarlabs.sc4j.engine.client.render.Affine2;
import org.fogofwarlabs.sc4j.engine.client.render.CellFieldTexture;
import org.fogofwarlabs.sc4j.engine.client.render.Texture;
import org.fogofwarlabs.sc4j.engine.client.render.TextureSampling;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.map.grid.GridTopology;
import org.fogofwarlabs.sc4j.engine.map.grid.IsometricGridTopology;
import org.fogofwarlabs.sc4j.engine.map.grid.SquareGridTopology;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Arrays;

/**
 * Tests that the fog layer writes the viewed player's sight into one texture over the map, keeps that texture while the sight changes, makes it
 * again for a new texel count, fades a sight change but shows a new viewed player or a time jump at once, and that the cell transform places
 * the texture's cells on the square and the isometric cells.
 */
final class FogLayerTest {
    private static final int WIDTH = 640;
    private static final int HEIGHT = 480;
    private static final int TICKS = 4;
    private static final int RAIDER_SLOT = 1;
    private static final int SOFT_TEXELS_PER_CELL = 4;
    private static final long FADE_MILLISECONDS = 360;

    private static final int CELL_SIZE = 32;
    private static final int ISOMETRIC_CELL_WIDTH = 64;
    private static final int ISOMETRIC_CELL_HEIGHT = 32;
    private static final int GRID_COLUMNS = 6;
    private static final int GRID_ROWS = 4;
    private static final float HALF = 0.5f;
    private static final float DELTA = 0.001f;

    private static @NotNull ViewTransform createViewport() {
        ViewTransform viewport = new ViewTransform(new SquareProjection());

        viewport.set(WIDTH, HEIGHT, 0, 0, 1);

        return viewport;
    }

    private static int @NotNull [] drawFresh(@NotNull GameView view, @NotNull ViewTransform viewport) {
        RecordingCanvas canvas = new RecordingCanvas(WIDTH, HEIGHT);

        try (FogLayer fresh = new FogLayer(canvas, view)) {
            fresh.draw(viewport);

            return canvas.getWrittenRows(canvas.getUploadedTextures().getFirst());
        }
    }

    private static int @NotNull [] findShown(@NotNull RecordingCanvas canvas) {
        return canvas.getWrittenRows(canvas.getUploadedTextures().getFirst());
    }

    private static float findValue(@NotNull GameView view, @NotNull Player player, @NotNull GridTopology tiles, int column, int row) {
        int x = tiles.getCenterX(column, row);
        int y = tiles.getCenterY(column, row);

        if (view.isVisible(player, x, y)) {
            return FogLayer.VISIBLE_VALUE;
        }

        return view.isExplored(player, x, y) ? FogLayer.EXPLORED_VALUE : FogLayer.UNEXPLORED_VALUE;
    }

    private static void assertCenters(@NotNull GridTopology grid) {
        Affine2 transform = new Affine2();

        VisibleCellRange.writeCellTransform(grid, transform);

        for (int row = 0; row < grid.getRowCount(); row++) {
            for (int column = 0; column < grid.getColumnCount(); column++) {
                Assertions.assertEquals(grid.getCenterX(column, row), transform.transformX(column + HALF, row + HALF), DELTA);
                Assertions.assertEquals(grid.getCenterY(column, row), transform.transformY(column + HALF, row + HALF), DELTA);
            }
        }
    }

    @Test
    void write_sight_should_give_each_tile_the_value_of_the_players_sight_at_once_or_as_a_target() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        GameView view = skirmish.getView();
        GridTopology tiles = view.getTerrain().getTileGrid();
        Player local = view.getLocalPlayer();
        Player raider = skirmish.getSession().getGame().getPlayer(RAIDER_SLOT);
        RecordingCanvas canvas = new RecordingCanvas(WIDTH, HEIGHT);

        Assertions.assertNotNull(local);

        skirmish.runTicks(TICKS);

        try (CellFieldTexture field = new CellFieldTexture(canvas, tiles.getColumnCount(), tiles.getRowCount(), 1, FogLayer.createPainter(0, 0));
             CellFieldTexture wrong = new CellFieldTexture(canvas, 1, 1, 1, FogLayer.createPainter(0, 0))) {
            int visible = 0;

            FogLayer.writeSight(view, local, field, false);
            field.setFadeMilliseconds(FADE_MILLISECONDS);
            FogLayer.writeSight(view, raider, field, true);

            for (int row = 0; row < tiles.getRowCount(); row++) {
                for (int column = 0; column < tiles.getColumnCount(); column++) {
                    float shown = findValue(view, local, tiles, column, row);

                    Assertions.assertEquals(shown, field.getValue(column, row), "the value is taken at once");
                    Assertions.assertEquals(findValue(view, raider, tiles, column, row), field.getTarget(column, row), "the fading value");

                    visible += shown == FogLayer.VISIBLE_VALUE ? 1 : 0;
                }
            }

            Assertions.assertTrue(visible > 0, "the local player sees the tiles around its units");
            Assertions.assertThrows(IllegalArgumentException.class, () -> FogLayer.writeSight(view, local, wrong, false));
        }
    }

    @Test
    void draw_should_cover_the_map_with_one_texture_that_follows_the_viewed_player_in_place() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        GameView view = skirmish.getView();
        GridTopology tiles = view.getTerrain().getTileGrid();
        RecordingCanvas canvas = new RecordingCanvas(WIDTH, HEIGHT);
        ViewTransform viewport = createViewport();

        skirmish.runTicks(TICKS);

        try (FogLayer layer = new FogLayer(canvas, view)) {
            layer.draw(viewport);

            Assertions.assertEquals(1, canvas.getUploadedTextures().size());

            Texture texture = canvas.getUploadedTextures().getFirst();

            Assertions.assertEquals(tiles.getColumnCount(), texture.getWidth(), "one texel a tile by default");
            Assertions.assertEquals(tiles.getRowCount(), texture.getHeight());
            Assertions.assertEquals(TextureSampling.NEAREST, texture.getSampling(), "sharp tiles by default");
            Assertions.assertEquals(1, canvas.findDrawings(RecordingCanvas.Kind.TEXTURE).size());

            view.setViewedPlayer(skirmish.getSession().getGame().getPlayer(RAIDER_SLOT));
            layer.update(new FrameTime());
            layer.draw(viewport);

            Assertions.assertEquals(1, canvas.getUploadedTextures().size(), "the new sight is written into the same texture");
            Assertions.assertTrue(canvas.getReleasedTextures().isEmpty());
            Assertions.assertEquals(2, canvas.findDrawings(RecordingCanvas.Kind.TEXTURE).size());

            view.setViewedPlayer(null);
            layer.draw(viewport);

            Assertions.assertEquals(2, canvas.findDrawings(RecordingCanvas.Kind.TEXTURE).size(), "no fog without a viewed player");
        }

        Assertions.assertEquals(canvas.getUploadedTextures(), canvas.getReleasedTextures(), "closing releases the texture");
    }

    @Test
    void a_fading_layer_should_set_only_the_targets_on_a_sight_change_and_reach_them_over_the_fade_time() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        GameView view = skirmish.getView();
        RecordingCanvas canvas = new RecordingCanvas(WIDTH, HEIGHT);
        ViewTransform viewport = createViewport();
        FrameTime frame = new FrameTime();

        try (FogLayer layer = new FogLayer(canvas, view)) {
            layer.setFadeMilliseconds(FADE_MILLISECONDS);
            layer.draw(viewport);

            int[] start = drawFresh(view, viewport);

            Assertions.assertArrayEquals(start, findShown(canvas), "the first drawing shows the fog at once");

            skirmish.runTicks(TICKS);

            int[] moved = drawFresh(view, viewport);

            Assertions.assertFalse(Arrays.equals(start, moved), "the sight changes over the ticks");

            layer.update(frame);
            layer.draw(viewport);

            Assertions.assertArrayEquals(start, findShown(canvas), "a sight change only sets the targets");

            frame.setMilliseconds(FADE_MILLISECONDS);
            layer.update(frame);
            layer.draw(viewport);

            Assertions.assertArrayEquals(moved, findShown(canvas), "the shades reach the new sight over the fade time");
        }
    }

    @Test
    void a_fading_layer_should_show_a_viewed_player_again_after_none_at_once() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        GameView view = skirmish.getView();
        Player local = view.getLocalPlayer();
        RecordingCanvas canvas = new RecordingCanvas(WIDTH, HEIGHT);
        ViewTransform viewport = createViewport();

        Assertions.assertNotNull(local);

        try (FogLayer layer = new FogLayer(canvas, view)) {
            layer.setFadeMilliseconds(FADE_MILLISECONDS);
            view.setViewedPlayer(local);
            layer.draw(viewport);
            view.setViewedPlayer(null);
            layer.draw(viewport);
            skirmish.runTicks(TICKS);
            view.setViewedPlayer(local);
            layer.update(new FrameTime());
            layer.draw(viewport);

            Assertions.assertArrayEquals(drawFresh(view, viewport), findShown(canvas), "the player's sight now, not the sight before none");
        }
    }

    @Test
    void a_fading_layer_should_show_the_fog_at_once_after_a_time_jump() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        GameView view = skirmish.getView();
        RecordingCanvas canvas = new RecordingCanvas(WIDTH, HEIGHT);
        ViewTransform viewport = createViewport();
        FrameTime frame = new FrameTime();

        try (FogLayer layer = new FogLayer(canvas, view)) {
            layer.setFadeMilliseconds(FADE_MILLISECONDS);
            layer.draw(viewport);
            skirmish.runTicks(TICKS);
            frame.setJumped(true);
            layer.update(frame);
            layer.draw(viewport);

            Assertions.assertArrayEquals(drawFresh(view, viewport), findShown(canvas));
        }
    }

    @Test
    void set_texels_per_cell_should_make_the_texture_again_at_the_next_drawing() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        GameView view = skirmish.getView();
        GridTopology tiles = view.getTerrain().getTileGrid();
        RecordingCanvas canvas = new RecordingCanvas(WIDTH, HEIGHT);
        ViewTransform viewport = createViewport();

        try (FogLayer layer = new FogLayer(canvas, view)) {
            layer.draw(viewport);
            layer.setTexelsPerCell(SOFT_TEXELS_PER_CELL);
            layer.setSmoothingPasses(1);
            layer.setFadeMilliseconds(FADE_MILLISECONDS);
            layer.setSampling(TextureSampling.LINEAR);

            Assertions.assertEquals(1, canvas.getReleasedTextures().size(), "a new texel count drops the texture");

            layer.draw(viewport);

            Texture texture = canvas.getUploadedTextures().getLast();

            Assertions.assertEquals(2, canvas.getUploadedTextures().size());
            Assertions.assertEquals(tiles.getColumnCount() * SOFT_TEXELS_PER_CELL, texture.getWidth());
            Assertions.assertEquals(TextureSampling.LINEAR, texture.getSampling());
            Assertions.assertEquals(FADE_MILLISECONDS, layer.getFadeMilliseconds());
            Assertions.assertThrows(IllegalArgumentException.class, () -> layer.setTexelsPerCell(0));
        }
    }

    @Test
    void write_cell_transform_should_place_the_cell_squares_on_the_square_and_isometric_cells() {
        assertCenters(new SquareGridTopology(CELL_SIZE, GRID_COLUMNS, GRID_ROWS));
        assertCenters(new IsometricGridTopology(ISOMETRIC_CELL_WIDTH, ISOMETRIC_CELL_HEIGHT, GRID_COLUMNS, GRID_ROWS));

        GridTopology isometric = new IsometricGridTopology(ISOMETRIC_CELL_WIDTH, ISOMETRIC_CELL_HEIGHT, GRID_COLUMNS, GRID_ROWS);
        Affine2 transform = new Affine2();

        VisibleCellRange.writeCellTransform(isometric, transform);

        Assertions.assertEquals(isometric.getCornerX(0, 0, 0), transform.transformX(0, 0), DELTA, "the texture's corner is the map's top corner");
        Assertions.assertEquals(isometric.getCornerY(0, 0, 0), transform.transformY(0, 0), DELTA);
    }
}
