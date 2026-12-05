package org.fogofwarlabs.sc4j.engine.terrain;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.map.grid.GridTopology;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Stores one small value per cell of a grid: a layer of a terrain, such as whether a cell is buildable ({@code 0} or {@code 1}), how high it
 * lies ({@code 0} up to {@value #MAXIMUM_VALUE}) or which tile it shows ({@code 0} up to {@value TerrainLayerKey#LARGEST_MAXIMUM_VALUE}). A new
 * layer is {@code 0} everywhere; a cell outside the grid reads as {@code 0}.
 * <p>
 * A layer is filled while its map is loaded and sealed with the map's terrain ({@link TerrainGrid#seal()}); a sealed layer changes no more. The
 * layers of a running game are the game's own copies ({@link GameTerrain}), which change only through the game terrain, or read and write their
 * cells through storage the game supplies ({@link TerrainStorage}).
 */
public final class TerrainLayer {
    /**
     * The largest value a cell of a layer holds unless the layer is created with another one.
     */
    public static final int MAXIMUM_VALUE = 255;

    private static final char @NotNull [] NO_VALUES = new char[0];

    private final @NotNull GridTopology grid;
    private final int maximumValue;
    private final int cellCount;

    private final char @NotNull [] values;
    private final @Nullable TerrainStorage storage;

    private boolean sealed;

    /**
     * Creates a {@link TerrainLayer} instance that is {@code 0} in every cell and holds values up to {@value #MAXIMUM_VALUE}.
     *
     * @param grid the grid of the layer's cells
     */
    public TerrainLayer(@NotNull GridTopology grid) {
        this(grid, MAXIMUM_VALUE);
    }

    /**
     * Creates a {@link TerrainLayer} instance that is {@code 0} in every cell.
     *
     * @param grid         the grid of the layer's cells
     * @param maximumValue the largest value a cell holds, {@code 1} up to {@value TerrainLayerKey#LARGEST_MAXIMUM_VALUE}
     * @throws IllegalArgumentException if the largest value is out of range
     */
    public TerrainLayer(@NotNull GridTopology grid, int maximumValue) {
        if (maximumValue < 1 || maximumValue > TerrainLayerKey.LARGEST_MAXIMUM_VALUE) {
            throw Exceptions.newIllegalArgumentException("The largest value of a terrain layer must be 1..{0}: {1}",
                                                         TerrainLayerKey.LARGEST_MAXIMUM_VALUE, maximumValue);
        }

        this.grid         = grid;
        this.maximumValue = maximumValue;
        this.cellCount    = grid.getColumnCount() * grid.getRowCount();

        this.values  = new char[this.cellCount];
        this.storage = null;

        this.sealed = false;
    }

    /**
     * Creates a {@link TerrainLayer} instance with the grid and values of another layer, sealed: a game terrain changes it through
     * {@link #writeCell}.
     *
     * @param source the layer whose grid and values the copy takes
     */
    TerrainLayer(@NotNull TerrainLayer source) {
        this.grid         = source.grid;
        this.maximumValue = source.maximumValue;
        this.cellCount    = source.cellCount;

        this.values  = new char[this.cellCount];
        this.storage = null;

        this.sealed = true;

        this.copyCells(source, 0, this.cellCount);
    }

    /**
     * Creates a {@link TerrainLayer} instance with the grid of another layer whose cells are those of a game's storage, sealed: a game terrain
     * changes it through {@link #writeCell}, and the game's own code through the storage.
     *
     * @param source  the layer whose grid and largest value the layer takes
     * @param storage the storage of the cells
     */
    TerrainLayer(@NotNull TerrainLayer source, @NotNull TerrainStorage storage) {
        this.grid         = source.grid;
        this.maximumValue = source.maximumValue;
        this.cellCount    = source.cellCount;

        this.values  = NO_VALUES;
        this.storage = storage;

        this.sealed = true;
    }

    /**
     * @return the grid of the layer's cells
     */
    public @NotNull GridTopology getGrid() {
        return this.grid;
    }

    /**
     * @return the largest value a cell holds
     */
    public int getMaximumValue() {
        return this.maximumValue;
    }

    /**
     * @return the number of cells, the column count times the row count of the grid
     */
    public int getCellCount() {
        return this.cellCount;
    }

    /**
     * @return {@code true} if the layer is sealed and {@link #set} fails, {@code false} otherwise
     */
    public boolean isSealed() {
        return this.sealed;
    }


    /**
     * Reads the value of a cell.
     *
     * @param column the column
     * @param row    the row
     * @return the value, {@code 0} for a cell outside the grid
     */
    public int get(int column, int row) {
        return this.grid.contains(column, row) ? this.readCell(row * this.grid.getColumnCount() + column) : 0;
    }

    /**
     * Checks whether a cell holds a value other than {@code 0}.
     *
     * @param column the column
     * @param row    the row
     * @return {@code true} if the cell's value is not {@code 0}, {@code false} otherwise or for a cell outside the grid
     */
    public boolean isSet(int column, int row) {
        return this.get(column, row) != 0;
    }

    /**
     * Sets the value of a cell while the map is loaded.
     *
     * @param column the column
     * @param row    the row
     * @param value  the value, {@code 0} up to the largest value of the layer
     * @throws IndexOutOfBoundsException if the cell is outside the grid
     * @throws IllegalArgumentException  if the value is outside its range
     * @throws IllegalStateException     if the layer is sealed
     */
    public void set(int column, int row, int value) {
        if (this.sealed) {
            throw Exceptions.newIllegalStateException("The terrain layer is sealed; the cell {0}, {1} cannot be set.", column, row);
        }

        this.writeCell(this.findCell(column, row, value), value);
    }

    /**
     * Seals the layer: later calls of {@link #set} fail. Sealing again has no effect.
     */
    void seal() {
        this.sealed = true;
    }

    /**
     * Returns the index of a cell after checking the cell and the value.
     *
     * @param column the column
     * @param row    the row
     * @param value  the value the cell is set to
     * @return the cell index, {@code row * columnCount + column}
     * @throws IndexOutOfBoundsException if the cell is outside the grid
     * @throws IllegalArgumentException  if the value is outside its range
     */
    int findCell(int column, int row, int value) {
        if (!this.grid.contains(column, row)) {
            throw Exceptions.newIndexOutOfBoundsException("The cell is outside the terrain layer: {0}, {1}", column, row);
        }

        this.checkValue(value);

        return row * this.grid.getColumnCount() + column;
    }

    /**
     * Checks that a value fits the layer.
     *
     * @param value the value
     * @throws IllegalArgumentException if the value is outside {@code 0} up to the largest value of the layer
     */
    void checkValue(int value) {
        if (value < 0 || value > this.maximumValue) {
            throw Exceptions.newIllegalArgumentException("A terrain layer value is outside 0..{0}: {1}", this.maximumValue, value);
        }
    }

    /**
     * @return the storage the cells are read from and written to, or {@code null} if the layer holds its cells itself
     */
    @Nullable TerrainStorage findStorage() {
        return this.storage;
    }

    /**
     * Reads the value of a cell.
     *
     * @param cell the cell index
     * @return the value of the cell
     */
    int readCell(int cell) {
        TerrainStorage cells = this.storage;

        return cells != null ? cells.read(cell) : this.values[cell];
    }

    /**
     * Writes the value of a cell, sealed or not.
     *
     * @param cell  the cell index
     * @param value the value, {@code 0} up to the largest value of the layer
     */
    void writeCell(int cell, int value) {
        TerrainStorage cells = this.storage;

        if (cells != null) {
            cells.write(cell, value);
        } else {
            this.values[cell] = (char) value;
        }
    }

    /**
     * Copies a range of cells from another layer of the same grid, sealed or not.
     *
     * @param source    the layer to copy from
     * @param firstCell the first cell index
     * @param cellCount the number of cells
     */
    void copyCells(@NotNull TerrainLayer source, int firstCell, int cellCount) {
        if (this.storage == null && source.storage == null) {
            System.arraycopy(source.values, firstCell, this.values, firstCell, cellCount);

            return;
        }

        for (int cell = firstCell; cell < firstCell + cellCount; cell++) {
            this.writeCell(cell, source.readCell(cell));
        }
    }
}
