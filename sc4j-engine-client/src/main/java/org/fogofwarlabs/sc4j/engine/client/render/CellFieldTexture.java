package org.fogofwarlabs.sc4j.engine.client.render;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

/**
 * Draws a grid of cell values as one texture: each cell has a value from {@code 0} to {@code 1} that moves to its target over a fade time
 * ({@link #update}), the values are smoothed over the neighbouring cells ({@link #setSmoothingPasses}), sampled between the cell centers at a
 * number of texels a cell and turned into texels by a {@link TexelPainter}.
 * <p>
 * Drawing composes the texels again only where values changed since the last drawing, or everywhere after {@link #invalidate()}, and writes
 * the changed texel rows into the same texture ({@link Texture#writeArgbRows}). Cell {@code (column, row)} covers the unit square from
 * {@code (column, row)} in cell coordinates ({@link #draw(Affine2)}).
 * <p>
 * A subclass may replace the smoothing pass ({@link #smooth}) and the sampling of the texels ({@link #sample}); each reads the cells at most
 * one cell around the cell it writes.
 * <p>
 * A new texture has no smoothing, no fade and {@link TextureSampling#LINEAR}; every value and target starts at {@code 0}.
 */
public class CellFieldTexture implements AutoCloseable {
    /**
     * Turns the value of a texel into its colour.
     */
    @FunctionalInterface
    public interface TexelPainter {
        /**
         * Creates a {@link TexelPainter} instance that spreads colours evenly over the values: the first colour at {@code 0}, the last at
         * {@code 1}, and each value between two colours mixed from them by its distance, channel by channel.
         *
         * @param colors the colours as drawing colours, packed {@code 0xRRGGBBAA} with straight alpha
         * @return the created {@link TexelPainter} instance, whose texels are packed {@code 0xAARRGGBB}
         * @throws IllegalArgumentException if no colour is given
         */
        static @NotNull TexelPainter gradient(int @NotNull ... colors) {
            if (colors.length == 0) {
                throw Exceptions.newIllegalArgumentException("A gradient requires a colour.");
            }

            int[] stops = new int[colors.length];

            for (int index = 0; index < colors.length; index++) {
                stops[index] = colors[index] >>> Byte.SIZE | colors[index] << ALPHA_SHIFT;
            }

            return (texelX, texelY, value) -> mixGradient(stops, value);
        }

        private static int mixGradient(int @NotNull [] stops, float value) {
            if (stops.length == 1 || value <= 0) {
                return stops[0];
            }

            if (value >= 1) {
                return stops[stops.length - 1];
            }

            float position = value * (stops.length - 1);
            int lower = (int) position;
            float share = position - lower;
            int first = stops[lower];
            int second = stops[lower + 1];
            int mixed = 0;

            for (int shift = 0; shift < Integer.SIZE; shift += Byte.SIZE) {
                int from = first >>> shift & CHANNEL_MASK;
                int to = second >>> shift & CHANNEL_MASK;

                mixed |= Math.round(from + (to - from) * share) << shift;
            }

            return mixed;
        }

        /**
         * Gives the colour of a texel.
         *
         * @param texelX the column of the texel
         * @param texelY the row of the texel
         * @param value  the smoothed value at the texel, {@code 0} to {@code 1}
         * @return the colour, packed {@code 0xAARRGGBB} with straight alpha
         */
        int paint(int texelX, int texelY, float value);
    }

    private static final int CHANNEL_MASK = 0xFF;
    private static final int ALPHA_SHIFT = 24;
    private static final int OPAQUE_WHITE = 0xFFFFFFFF;
    private static final float HALF = 0.5f;

    private static final float CENTER_WEIGHT = 4;
    private static final float SIDE_WEIGHT = 2;
    private static final float CORNER_WEIGHT = 1;
    private static final float WEIGHT_SUM = 16;

    private static final int NONE = -1;


    private final @NotNull Canvas canvas;

    private final int columnCount;
    private final int rowCount;
    private final int texelsPerCell;
    private final int texelColumns;
    private final int texelRows;
    private final @NotNull TexelPainter painter;

    private int smoothingPasses;
    private long fadeMilliseconds;

    private final float @NotNull [] targets;
    private final float @NotNull [] values;
    private float @NotNull [] @NotNull [] smoothed;
    private final int @NotNull [] pixels;
    private boolean fading;

    private final @NotNull Texture texture;

    private int dirtyLeft;
    private int dirtyTop;
    private int dirtyRight;
    private int dirtyBottom;

    /**
     * Creates a {@link CellFieldTexture} instance and uploads its texture to the canvas's device.
     *
     * @param canvas        the canvas the texture is drawn on
     * @param columnCount   the number of cell columns, positive
     * @param rowCount      the number of cell rows, positive
     * @param texelsPerCell the number of texels along a cell, positive
     * @param painter       turns the smoothed values into texels
     * @throws IllegalArgumentException if a count is not positive
     */
    public CellFieldTexture(@NotNull Canvas canvas, int columnCount, int rowCount, int texelsPerCell, @NotNull TexelPainter painter) {
        if (columnCount <= 0 || rowCount <= 0 || texelsPerCell <= 0) {
            throw Exceptions.newIllegalArgumentException("Invalid cell field texture of {0} by {1} cells, {2} texels a cell", columnCount, rowCount,
                                                         texelsPerCell);
        }

        int cellCount = columnCount * rowCount;

        this.canvas = canvas;

        this.columnCount   = columnCount;
        this.rowCount      = rowCount;
        this.texelsPerCell = texelsPerCell;
        this.texelColumns  = columnCount * texelsPerCell;
        this.texelRows     = rowCount * texelsPerCell;
        this.painter       = painter;

        this.smoothingPasses  = 0;
        this.fadeMilliseconds = 0;

        this.targets  = new float[cellCount];
        this.values   = new float[cellCount];
        this.smoothed = new float[0][];
        this.pixels   = new int[this.texelColumns * this.texelRows];
        this.fading   = false;

        this.texture = canvas.uploadTexture(this.texelColumns, this.texelRows, this.pixels, TextureSampling.LINEAR);

        this.dirtyLeft   = 0;
        this.dirtyTop    = 0;
        this.dirtyRight  = columnCount - 1;
        this.dirtyBottom = rowCount - 1;
    }

    /**
     * @return the number of cell columns
     */
    public int getColumnCount() {
        return this.columnCount;
    }

    /**
     * @return the number of cell rows
     */
    public int getRowCount() {
        return this.rowCount;
    }

    /**
     * @return the number of texels along a cell
     */
    public int getTexelsPerCell() {
        return this.texelsPerCell;
    }

    /**
     * @return the number of smoothing passes, each over the cell and its eight neighbours
     */
    public int getSmoothingPasses() {
        return this.smoothingPasses;
    }

    /**
     * Sets the number of smoothing passes. Each pass makes every cell the mean of itself and its eight neighbours, weighted {@code 4} for the
     * cell, {@code 2} for a side and {@code 1} for a corner; a neighbour beyond the grid's edge counts as the nearest edge cell.
     *
     * @param smoothingPasses the number of passes, not negative
     * @throws IllegalArgumentException if the number is negative
     */
    public void setSmoothingPasses(int smoothingPasses) {
        if (smoothingPasses < 0) {
            throw Exceptions.newIllegalArgumentException("Invalid smoothing pass count: {0}", smoothingPasses);
        }

        if (smoothingPasses == this.smoothingPasses) {
            return;
        }

        this.smoothingPasses = smoothingPasses;
        this.smoothed        = new float[smoothingPasses][this.values.length];

        this.invalidate();
    }

    /**
     * @return the time a value takes to move from {@code 0} to {@code 1} in milliseconds, {@code 0} if it moves at once
     */
    public long getFadeMilliseconds() {
        return this.fadeMilliseconds;
    }

    /**
     * Sets the time a value takes to move from {@code 0} to {@code 1}.
     *
     * @param fadeMilliseconds the time in milliseconds, {@code 0} to move at once
     * @throws IllegalArgumentException if the time is negative
     */
    public void setFadeMilliseconds(long fadeMilliseconds) {
        if (fadeMilliseconds < 0) {
            throw Exceptions.newIllegalArgumentException("Invalid fade time: {0}", fadeMilliseconds);
        }

        this.fadeMilliseconds = fadeMilliseconds;
    }

    /**
     * @return the sampling of the texture
     */
    public @NotNull TextureSampling getSampling() {
        return this.texture.getSampling();
    }

    /**
     * Sets how the texture is sampled: {@link TextureSampling#LINEAR} blends the texels, {@link TextureSampling#NEAREST} shows each texel as a
     * square.
     *
     * @param sampling the sampling
     */
    public void setSampling(@NotNull TextureSampling sampling) {
        this.texture.setSampling(sampling);
    }

    /**
     * Gives the value a cell fades to.
     *
     * @param column the cell column
     * @param row    the cell row
     * @return the target, {@code 0} to {@code 1}
     */
    public float getTarget(int column, int row) {
        return this.targets[this.toCell(column, row)];
    }

    /**
     * Sets the value a cell fades to: the value moves to it in the next updates ({@link #update}), or at once without a fade time.
     *
     * @param column the cell column
     * @param row    the cell row
     * @param target the target, clamped to {@code 0} to {@code 1}
     */
    public void setTarget(int column, int row, float target) {
        if (this.fadeMilliseconds == 0) {
            this.setValue(column, row, target);

            return;
        }

        int cell = this.toCell(column, row);
        float clamped = Math.clamp(target, 0, 1);

        this.targets[cell] = clamped;

        this.fading = this.fading || this.values[cell] != clamped;
    }

    /**
     * Gives the value of a cell now, on the way to its target ({@link #update}). The drawing smooths ({@link #setSmoothingPasses}) and samples
     * ({@link #sample}) the values, so the drawn value may differ.
     *
     * @param column the cell column
     * @param row    the cell row
     * @return the value, {@code 0} to {@code 1}
     */
    public float getValue(int column, int row) {
        return this.values[this.toCell(column, row)];
    }

    /**
     * Sets the value and the target of a cell, without a fade.
     *
     * @param column the cell column
     * @param row    the cell row
     * @param value  the value, clamped to {@code 0} to {@code 1}
     */
    public void setValue(int column, int row, float value) {
        int cell = this.toCell(column, row);
        float clamped = Math.clamp(value, 0, 1);

        this.targets[cell] = clamped;

        if (this.values[cell] != clamped) {
            this.values[cell] = clamped;

            this.markDirty(column, row);
        }
    }


    /**
     * Moves every value to its target by the share of the fade time that passed.
     *
     * @param milliseconds the time since the last update in milliseconds
     */
    public void update(long milliseconds) {
        if (!this.fading || milliseconds <= 0) {
            return;
        }

        float step = this.fadeMilliseconds > 0 ? (float) milliseconds / this.fadeMilliseconds : 1;
        boolean moving = false;

        for (int row = 0; row < this.rowCount; row++) {
            for (int column = 0; column < this.columnCount; column++) {
                int cell = row * this.columnCount + column;
                float value = this.values[cell];
                float target = this.targets[cell];

                if (value == target) {
                    continue;
                }

                value = value < target ? Math.min(value + step, target) : Math.max(value - step, target);

                this.values[cell] = value;

                moving = moving || value != target;

                this.markDirty(column, row);
            }
        }

        this.fading = moving;
    }

    /**
     * Marks every texel to be composed again at the next drawing, for a painter whose colours changed.
     */
    public void invalidate() {
        this.dirtyLeft   = 0;
        this.dirtyTop    = 0;
        this.dirtyRight  = this.columnCount - 1;
        this.dirtyBottom = this.rowCount - 1;
    }

    /**
     * Draws the whole texture into a rectangle, after composing the texels whose values changed.
     *
     * @param x      the left coordinate
     * @param y      the top coordinate
     * @param width  the drawn width
     * @param height the drawn height
     */
    public void draw(float x, float y, float width, float height) {
        this.compose();
        this.canvas.drawTexture(this.texture, x, y, width, height, OPAQUE_WHITE);
    }

    /**
     * Draws the whole texture over the cells as a transform places them, after composing the texels whose values changed: the transform maps
     * cell coordinates, where cell {@code (column, row)} covers the unit square from {@code (column, row)}, to the coordinates of the canvas.
     *
     * @param transform the transform from cell coordinates to canvas coordinates, read at the call
     */
    public void draw(@NotNull Affine2 transform) {
        this.compose();

        CanvasState state = this.canvas.save();

        try {
            this.canvas.transform(transform);
            this.canvas.drawTexture(this.texture, 0, 0, this.columnCount, this.rowCount, OPAQUE_WHITE);
        } finally {
            state.close();
        }
    }

    /**
     * Smooths one pass of cell values over a cell rectangle: makes each cell of the rectangle the mean of itself and its eight neighbours in the
     * source, weighted {@code 4} for the cell, {@code 2} for a side and {@code 1} for a corner, a neighbour beyond the grid's edge taken as the
     * nearest edge cell. A pass reads the source at most one cell around the cell it writes.
     *
     * @param source the cell values of the previous pass, row-major
     * @param target the cell values of this pass, row-major; only the rectangle's cells are written
     * @param left   the first cell column
     * @param top    the first cell row
     * @param right  the last cell column
     * @param bottom the last cell row
     */
    protected void smooth(float @NotNull [] source, float @NotNull [] target, int left, int top, int right, int bottom) {
        for (int row = top; row <= bottom; row++) {
            int above = Math.max(row - 1, 0) * this.columnCount;
            int middle = row * this.columnCount;
            int below = Math.min(row + 1, this.rowCount - 1) * this.columnCount;

            for (int column = left; column <= right; column++) {
                int previous = Math.max(column - 1, 0);
                int next = Math.min(column + 1, this.columnCount - 1);
                float corners = source[above + previous] + source[above + next] + source[below + previous] + source[below + next];
                float sides = source[above + column] + source[below + column] + source[middle + previous] + source[middle + next];

                target[middle + column] = (source[middle + column] * CENTER_WEIGHT + sides * SIDE_WEIGHT + corners * CORNER_WEIGHT) / WEIGHT_SUM;
            }
        }
    }

    /**
     * Gives the value at a texel from the smoothed cell values: mixes the four cell centers around the texel's center by their distance, a
     * center beyond the grid's edge taken as the nearest edge cell. A sample reads the cells at most one cell around the cell of the texel.
     *
     * @param cells  the smoothed cell values, row-major
     * @param texelX the column of the texel
     * @param texelY the row of the texel
     * @return the value at the texel, {@code 0} to {@code 1}
     */
    protected float sample(float @NotNull [] cells, int texelX, int texelY) {
        float cellX = (texelX + HALF) / this.texelsPerCell - HALF;
        float cellY = (texelY + HALF) / this.texelsPerCell - HALF;
        int left = Math.clamp((int) Math.floor(cellX), 0, this.columnCount - 1);
        int right = Math.min(left + 1, this.columnCount - 1);
        int upper = Math.clamp((int) Math.floor(cellY), 0, this.rowCount - 1);
        int lower = Math.min(upper + 1, this.rowCount - 1);
        float shareX = Math.clamp(cellX - left, 0, 1);
        float shareY = Math.clamp(cellY - upper, 0, 1);
        int upperRow = upper * this.columnCount;
        int lowerRow = lower * this.columnCount;
        float top = cells[upperRow + left] * (1 - shareX) + cells[upperRow + right] * shareX;
        float bottom = cells[lowerRow + left] * (1 - shareX) + cells[lowerRow + right] * shareX;

        return top * (1 - shareY) + bottom * shareY;
    }

    /**
     * Composes the texels the changed values reach and writes their rows: smooths the values around the changed cells, samples them at the
     * texels and paints the texels.
     */
    private void compose() {
        if (this.dirtyLeft == NONE) {
            return;
        }

        float[] source = this.values;

        for (int pass = 0; pass < this.smoothingPasses; pass++) {
            float[] target = this.smoothed[pass];
            int margin = pass + 1;

            this.smooth(source, target, Math.max(this.dirtyLeft - margin, 0), Math.max(this.dirtyTop - margin, 0),
                        Math.min(this.dirtyRight + margin, this.columnCount - 1), Math.min(this.dirtyBottom + margin, this.rowCount - 1));

            source = target;
        }

        int reach = this.smoothingPasses + 1;
        int firstTexelX = Math.max(this.dirtyLeft - reach, 0) * this.texelsPerCell;
        int firstTexelY = Math.max(this.dirtyTop - reach, 0) * this.texelsPerCell;
        int lastTexelX = (Math.min(this.dirtyRight + reach, this.columnCount - 1) + 1) * this.texelsPerCell - 1;
        int lastTexelY = (Math.min(this.dirtyBottom + reach, this.rowCount - 1) + 1) * this.texelsPerCell - 1;

        for (int texelY = firstTexelY; texelY <= lastTexelY; texelY++) {
            for (int texelX = firstTexelX; texelX <= lastTexelX; texelX++) {
                this.pixels[texelY * this.texelColumns + texelX] = this.painter.paint(texelX, texelY, this.sample(source, texelX, texelY));
            }
        }

        this.texture.writeArgbRows(firstTexelY, lastTexelY, this.pixels);

        this.dirtyLeft = NONE;
    }

    private int toCell(int column, int row) {
        if (column < 0 || column >= this.columnCount || row < 0 || row >= this.rowCount) {
            throw Exceptions.newIndexOutOfBoundsException("No cell ({0}, {1}) in {2} by {3} cells", column, row, this.columnCount, this.rowCount);
        }

        return row * this.columnCount + column;
    }

    private void markDirty(int column, int row) {
        if (this.dirtyLeft == NONE) {
            this.dirtyLeft   = column;
            this.dirtyTop    = row;
            this.dirtyRight  = column;
            this.dirtyBottom = row;

            return;
        }

        this.dirtyLeft   = Math.min(this.dirtyLeft, column);
        this.dirtyTop    = Math.min(this.dirtyTop, row);
        this.dirtyRight  = Math.max(this.dirtyRight, column);
        this.dirtyBottom = Math.max(this.dirtyBottom, row);
    }


    /**
     * Disposes resources: releases the texture.
     */
    @Override
    public void close() {
        this.texture.close();
    }
}
