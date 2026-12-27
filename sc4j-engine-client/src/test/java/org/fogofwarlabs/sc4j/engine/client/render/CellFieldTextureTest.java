package org.fogofwarlabs.sc4j.engine.client.render;

import org.fogofwarlabs.sc4j.engine.client.world.layer.RecordingCanvas;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

/**
 * Tests that a cell field texture fades its values, smooths them over the neighbouring cells and composes only the texel rows a change reaches,
 * in the texture it uploaded once.
 */
final class CellFieldTextureTest {
    private static final int CANVAS_SIZE = 64;
    private static final long FADE_MILLISECONDS = 100;
    private static final float DELTA = 0.0001f;

    private static final int COLUMNS = 4;
    private static final int ROWS = 10;
    private static final int TEXELS_PER_CELL = 2;
    private static final int CHANGED_ROW = 5;

    private static final int GRID_SIZE = 9;
    private static final int SMOOTHING_PASSES = 2;
    private static final int SMALL_GRID_SIZE = 5;
    private static final float CENTER_SHARE = 4 / 16f;
    private static final float SIDE_SHARE = 2 / 16f;
    private static final float CORNER_SHARE = 1 / 16f;

    private static final int TRANSPARENT = 0x00000000;
    private static final int FOG = 0x00000080;
    private static final int BLACK = 0x000000FF;
    private static final int RED = 0xFF000080;
    private static final int FOG_TEXEL = 0x80000000;
    private static final int BLACK_TEXEL = 0xFF000000;
    private static final int QUARTER_TEXEL = 0x40000000;
    private static final int RED_TEXEL = 0x80FF0000;
    private static final float SAMPLED_VALUE = 0.75f;

    /**
     * Records the value of the last painted texel of a grid and the rows painted since the last reset.
     */
    private static final class RecordingPainter implements CellFieldTexture.TexelPainter {
        private final int texelColumns;

        private final float @NotNull [] values;
        private int firstRow;
        private int lastRow;

        private RecordingPainter(int texelColumns, int texelRows) {
            this.texelColumns = texelColumns;

            this.values   = new float[texelColumns * texelRows];
            this.firstRow = Integer.MAX_VALUE;
            this.lastRow  = Integer.MIN_VALUE;
        }

        private void reset() {
            this.firstRow = Integer.MAX_VALUE;
            this.lastRow  = Integer.MIN_VALUE;
        }

        /**
         * Gives the colour of a texel.
         *
         * @param texelX the column of the texel
         * @param texelY the row of the texel
         * @param value  the smoothed value at the texel, {@code 0} to {@code 1}
         * @return the colour, packed {@code 0xAARRGGBB} with straight alpha
         */
        @Override
        public int paint(int texelX, int texelY, float value) {
            this.values[texelY * this.texelColumns + texelX] = value;

            this.firstRow = Math.min(this.firstRow, texelY);
            this.lastRow  = Math.max(this.lastRow, texelY);

            return 0;
        }
    }

    @Test
    void set_target_should_fade_the_value_over_the_fade_time_and_move_at_once_without_one() {
        RecordingCanvas canvas = new RecordingCanvas(CANVAS_SIZE, CANVAS_SIZE);

        try (CellFieldTexture field = new CellFieldTexture(canvas, 2, 1, 1, new RecordingPainter(2, 1))) {
            field.setFadeMilliseconds(FADE_MILLISECONDS);
            field.setTarget(0, 0, 1);

            Assertions.assertEquals(0, field.getValue(0, 0));
            Assertions.assertEquals(1, field.getTarget(0, 0));

            field.update(FADE_MILLISECONDS / 2);

            Assertions.assertEquals(0.5f, field.getValue(0, 0), DELTA, "half the fade time moves half the way");

            field.update(FADE_MILLISECONDS);

            Assertions.assertEquals(1, field.getValue(0, 0), "the value stops at its target");

            field.setValue(1, 0, 2);

            Assertions.assertEquals(1, field.getValue(1, 0), "a set value is clamped and taken at once");

            field.setFadeMilliseconds(0);
            field.setTarget(0, 0, 0);

            Assertions.assertEquals(0, field.getValue(0, 0), "without a fade time the target is taken at once");
        }
    }

    @Test
    void draw_should_compose_only_the_texel_rows_a_change_reaches_in_the_same_texture() {
        RecordingCanvas canvas = new RecordingCanvas(CANVAS_SIZE, CANVAS_SIZE);
        RecordingPainter painter = new RecordingPainter(COLUMNS * TEXELS_PER_CELL, ROWS * TEXELS_PER_CELL);

        try (CellFieldTexture field = new CellFieldTexture(canvas, COLUMNS, ROWS, TEXELS_PER_CELL, painter)) {
            field.draw(0, 0, CANVAS_SIZE, CANVAS_SIZE);

            Assertions.assertEquals(0, painter.firstRow, "the first drawing composes every row");
            Assertions.assertEquals(ROWS * TEXELS_PER_CELL - 1, painter.lastRow);

            painter.reset();
            field.draw(0, 0, CANVAS_SIZE, CANVAS_SIZE);

            Assertions.assertEquals(Integer.MAX_VALUE, painter.firstRow, "a drawing without a change composes nothing");

            field.setValue(1, CHANGED_ROW, 1);
            field.draw(new Affine2());

            Assertions.assertEquals((CHANGED_ROW - 1) * TEXELS_PER_CELL, painter.firstRow, "the rows of the changed cell and its neighbours");
            Assertions.assertEquals((CHANGED_ROW + 2) * TEXELS_PER_CELL - 1, painter.lastRow);
            Assertions.assertEquals(1, canvas.getUploadedTextures().size(), "the texture is uploaded once");
            Assertions.assertTrue(canvas.getReleasedTextures().isEmpty());
            Assertions.assertEquals(3, canvas.findDrawings(RecordingCanvas.Kind.TEXTURE).size());
        }

        Assertions.assertEquals(canvas.getUploadedTextures(), canvas.getReleasedTextures(), "closing releases the texture");
    }

    @Test
    void smoothing_should_weigh_the_neighbours_and_stay_whole_over_changes_drawn_apart() {
        RecordingCanvas canvas = new RecordingCanvas(CANVAS_SIZE, CANVAS_SIZE);
        RecordingPainter small = new RecordingPainter(SMALL_GRID_SIZE, SMALL_GRID_SIZE);
        RecordingPainter apart = new RecordingPainter(GRID_SIZE, GRID_SIZE);
        RecordingPainter together = new RecordingPainter(GRID_SIZE, GRID_SIZE);
        int center = SMALL_GRID_SIZE / 2;

        try (CellFieldTexture kernel = new CellFieldTexture(canvas, SMALL_GRID_SIZE, SMALL_GRID_SIZE, 1, small);
             CellFieldTexture drawnApart = new CellFieldTexture(canvas, GRID_SIZE, GRID_SIZE, 1, apart);
             CellFieldTexture drawnTogether = new CellFieldTexture(canvas, GRID_SIZE, GRID_SIZE, 1, together)) {
            kernel.setSmoothingPasses(1);
            kernel.setValue(center, center, 1);
            kernel.draw(0, 0, CANVAS_SIZE, CANVAS_SIZE);

            Assertions.assertEquals(CENTER_SHARE, small.values[center * SMALL_GRID_SIZE + center], DELTA);
            Assertions.assertEquals(SIDE_SHARE, small.values[center * SMALL_GRID_SIZE + center + 1], DELTA);
            Assertions.assertEquals(CORNER_SHARE, small.values[(center + 1) * SMALL_GRID_SIZE + center + 1], DELTA);
            Assertions.assertEquals(0, small.values[0], DELTA, "two cells away the value stays");

            drawnApart.setSmoothingPasses(SMOOTHING_PASSES);
            drawnApart.draw(0, 0, CANVAS_SIZE, CANVAS_SIZE);
            drawnApart.setValue(2, 2, 1);
            drawnApart.draw(0, 0, CANVAS_SIZE, CANVAS_SIZE);
            drawnApart.setValue(GRID_SIZE - 3, GRID_SIZE - 2, 1);
            drawnApart.draw(0, 0, CANVAS_SIZE, CANVAS_SIZE);

            drawnTogether.setSmoothingPasses(SMOOTHING_PASSES);
            drawnTogether.setValue(2, 2, 1);
            drawnTogether.setValue(GRID_SIZE - 3, GRID_SIZE - 2, 1);
            drawnTogether.draw(0, 0, CANVAS_SIZE, CANVAS_SIZE);

            Assertions.assertArrayEquals(together.values, apart.values, DELTA, Arrays.toString(apart.values));
        }
    }

    @Test
    void gradient_should_spread_the_drawing_colours_evenly_over_the_values_as_texels() {
        CellFieldTexture.TexelPainter painter = CellFieldTexture.TexelPainter.gradient(TRANSPARENT, FOG, BLACK);

        Assertions.assertEquals(TRANSPARENT, painter.paint(0, 0, 0));
        Assertions.assertEquals(QUARTER_TEXEL, painter.paint(0, 0, 0.25f));
        Assertions.assertEquals(FOG_TEXEL, painter.paint(0, 0, 0.5f));
        Assertions.assertEquals(BLACK_TEXEL, painter.paint(0, 0, 1));
        Assertions.assertEquals(RED_TEXEL, CellFieldTexture.TexelPainter.gradient(RED).paint(0, 0, SAMPLED_VALUE));
        Assertions.assertThrows(IllegalArgumentException.class, CellFieldTexture.TexelPainter::gradient);
    }

    @Test
    void draw_should_write_the_painted_texels_into_the_texture_rows() {
        RecordingCanvas canvas = new RecordingCanvas(CANVAS_SIZE, CANVAS_SIZE);

        try (CellFieldTexture field = new CellFieldTexture(canvas, 2, 1, 1, CellFieldTexture.TexelPainter.gradient(TRANSPARENT, RED))) {
            field.setValue(1, 0, 1);
            field.draw(0, 0, CANVAS_SIZE, CANVAS_SIZE);

            int[] rows = canvas.getWrittenRows(canvas.getUploadedTextures().getFirst());

            Assertions.assertEquals(TRANSPARENT, rows[0]);
            Assertions.assertEquals(RED_TEXEL, rows[1], "the texture's rows hold the painted colour");
        }
    }

    @Test
    void a_subclass_should_replace_the_smoothing_and_sampling_steps() {
        RecordingCanvas canvas = new RecordingCanvas(CANVAS_SIZE, CANVAS_SIZE);
        RecordingPainter painter = new RecordingPainter(SMALL_GRID_SIZE, SMALL_GRID_SIZE);
        int[] smoothedCells = new int[1];

        CellFieldTexture field = new CellFieldTexture(canvas, SMALL_GRID_SIZE, SMALL_GRID_SIZE, 1, painter) {
            @Override
            protected void smooth(float @NotNull [] source, float @NotNull [] target, int left, int top, int right, int bottom) {
                smoothedCells[0] += (right - left + 1) * (bottom - top + 1);

                System.arraycopy(source, 0, target, 0, source.length);
            }

            @Override
            protected float sample(float @NotNull [] cells, int texelX, int texelY) {
                return texelX == texelY ? SAMPLED_VALUE : cells[texelY * SMALL_GRID_SIZE + texelX];
            }
        };

        try (field) {
            field.setSmoothingPasses(1);
            field.setValue(1, 0, 1);
            field.draw(0, 0, CANVAS_SIZE, CANVAS_SIZE);

            Assertions.assertEquals(SMALL_GRID_SIZE * SMALL_GRID_SIZE, smoothedCells[0], "the first drawing smooths every cell");
            Assertions.assertEquals(SAMPLED_VALUE, painter.values[0], DELTA, "the subclass samples the texels");
            Assertions.assertEquals(1, painter.values[1], DELTA, "without the default smoothing the value stays sharp");
            Assertions.assertEquals(0, painter.values[2], DELTA);
        }
    }
}
