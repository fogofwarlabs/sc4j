package org.fogofwarlabs.sc4j.engine.terrain;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.type.MovementLayer;
import org.fogofwarlabs.sc4j.engine.map.grid.GridTopology;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Holds the terrain of one running game: its own copy of every layer of the map's sealed terrain ({@link TerrainGrid}) and of every layer the game
 * definition adds, which the game changes freely while it runs: ground that spreads under buildings, a wall that is destroyed, the tile a cell
 * shows ({@link TerrainLayerKey#TILE}), the amount left in a field. The systems read the terrain of their game here
 * ({@link org.fogofwarlabs.sc4j.engine.game.Game#getTerrain()}), never the map's, so a change reaches every system of the game and no other game
 * of the map.
 * <p>
 * A change sets one cell ({@link #set}), a rectangle ({@link #fill}), a set of cells ({@link #setCells}) or a whole layer ({@link #fillLayer}) of
 * one layer; {@link #setBuildable}, {@link #setElevation} and {@link #setPassable} are the single-cell changes of the engine layers. Every change is
 * heard once by the listeners ({@link TerrainChangeListener}, {@link #addListener}) with the rectangle that holds its cells, and counts once
 * ({@link #getChangeCount()}, for a reader that only needs to know that something changed; the count is not game state).
 * <p>
 * A layer is cut into chunks of {@value #CHUNK_CELLS} cells in cell order. A chunk with a changed cell is listed until a restore lists it no more;
 * the state hash mixes, per layer, the number of listed chunks and each listed chunk with a digest of its cells, recomputed only when the chunk
 * changed since the last hash; the state snapshot writes the listed chunks with their cells. A restore puts the listed chunks back to the map's
 * values, then reads the snapshot's chunks, so its cost follows what changed, not the map's size.
 * <p>
 * A layer may live in storage the game supplies ({@link TerrainStorage}, set with
 * {@link org.fogofwarlabs.sc4j.engine.game.GameDefinition.Builder#setTerrainStorage}), such as game memory that the game's own code writes as
 * well: the layer reads and writes its cells there, so it never goes stale. When the terrain is created it lists the chunks in which the
 * storage differs from the map's layer. The game reports the writes of its own code ({@link #reportChange}): the reported cells' chunks are
 * listed and the listeners hear the change, so the hash, the snapshot and the listeners cover the layer as they cover the other layers, and a
 * restore writes the storage back. A storage of the game's own state ({@link TerrainStorage#isGameState()}) is left out of the hash and the
 * snapshot, and the game reports its changes and restores.
 * <p>
 * Determinism contract: the queries change nothing and allocate nothing; neither does a change. A cell outside the map passes nothing, takes no
 * building and is {@code 0} in every layer.
 */
public final class GameTerrain implements StateHashContributor, SnapshotContributor {
    /**
     * The number of cells of a chunk.
     */
    public static final int CHUNK_CELLS = 256;

    /**
     * The changes of one layer: the game's copy of the layer, or the layer over the game's storage, and its listed chunks with their digests.
     */
    private static final class LayerChanges {
        private final @NotNull TerrainLayerKey key;
        private final @NotNull TerrainLayer source;
        private final @NotNull TerrainLayer layer;
        private final boolean gameState;

        private final boolean @NotNull [] listed;
        private final boolean @NotNull [] stale;
        private final long @NotNull [] digests;
        private int listedCount;

        /**
         * Creates a {@link LayerChanges} instance with a copy of a layer, or a layer over a game's storage with the chunks listed in which the
         * storage differs from the map's layer.
         *
         * @param key     the key of the layer
         * @param source  the layer of the map's terrain
         * @param storage the game's storage of the layer, or {@code null} for a copy
         */
        LayerChanges(@NotNull TerrainLayerKey key, @NotNull TerrainLayer source, @Nullable TerrainStorage storage) {
            int chunkCount = (source.getCellCount() + CHUNK_CELLS - 1) / CHUNK_CELLS;

            this.key       = key;
            this.source    = source;
            this.layer     = storage != null ? new TerrainLayer(source, storage) : new TerrainLayer(source);
            this.gameState = storage != null && storage.isGameState();

            this.listed      = new boolean[chunkCount];
            this.stale       = new boolean[chunkCount];
            this.digests     = new long[chunkCount];
            this.listedCount = 0;

            if (storage != null && !this.gameState) {
                this.listDifferences();
            }
        }

        /**
         * Lists every chunk in which the layer differs from the map's layer.
         */
        private void listDifferences() {
            for (int cell = 0; cell < this.layer.getCellCount(); cell++) {
                if (this.layer.readCell(cell) != this.source.readCell(cell)) {
                    this.list(cell / CHUNK_CELLS);
                }
            }
        }

        /**
         * Sets the value of a cell and lists its chunk.
         */
        void set(int cell, int value) {
            this.list(cell / CHUNK_CELLS);
            this.layer.writeCell(cell, value);
        }

        /**
         * Lists the chunks of a cell range whose values changed in the game's storage.
         */
        void listCells(int firstCell, int lastCell) {
            for (int chunk = firstCell / CHUNK_CELLS; chunk <= lastCell / CHUNK_CELLS; chunk++) {
                this.list(chunk);
            }
        }

        /**
         * Lists a chunk whose cells changed, unless the layer is game state of its own; its digest is recomputed at the next hash.
         */
        private void list(int chunk) {
            if (this.gameState) {
                return;
            }

            if (!this.listed[chunk]) {
                this.listed[chunk] = true;
                this.listedCount++;
            }

            this.stale[chunk] = true;
        }

        /**
         * @return the number of cells of a chunk of this layer, shorter for the last chunk
         */
        int getChunkLength(int chunk) {
            return Math.min(CHUNK_CELLS, this.layer.getCellCount() - chunk * CHUNK_CELLS);
        }

        /**
         * Puts every listed chunk back to the values of the map's layer and lists no chunk.
         *
         * @return the first and the last reverted cell as {@code first * cellCount + last}, or {@code -1} if no chunk was listed
         */
        long revert() {
            long range = -1L;

            for (int chunk = 0; chunk < this.listed.length && this.listedCount > 0; chunk++) {
                if (!this.listed[chunk]) {
                    continue;
                }

                this.layer.copyCells(this.source, chunk * CHUNK_CELLS, this.getChunkLength(chunk));

                this.listed[chunk] = false;
                this.listedCount--;

                range = this.widen(range, chunk);
            }

            return range;
        }

        /**
         * Widens a cell range by the cells of a chunk.
         */
        long widen(long range, int chunk) {
            long cellCount = this.layer.getCellCount();
            long first = chunk * (long) CHUNK_CELLS;
            long last = first + this.getChunkLength(chunk) - 1;

            if (range < 0) {
                return first * cellCount + last;
            }

            return Math.min(range / cellCount, first) * cellCount + Math.max(range % cellCount, last);
        }

        void contributeStateHash(@NotNull StateHash hash, @NotNull StateHash chunkHash) {
            if (this.gameState) {
                return;
            }

            hash.mix(this.listedCount);

            for (int chunk = 0; chunk < this.listed.length; chunk++) {
                if (!this.listed[chunk]) {
                    continue;
                }

                if (this.stale[chunk]) {
                    int firstCell = chunk * CHUNK_CELLS;
                    int lastCell = firstCell + this.getChunkLength(chunk);

                    chunkHash.reset();

                    for (int cell = firstCell; cell < lastCell; cell++) {
                        chunkHash.mix(this.layer.readCell(cell));
                    }

                    this.digests[chunk] = chunkHash.getValue();
                    this.stale[chunk]   = false;
                }

                hash.mix(chunk);
                hash.mixLong(this.digests[chunk]);
            }
        }

        void writeSnapshot(@NotNull StateSnapshotWriter writer) {
            if (this.gameState) {
                return;
            }

            writer.writeInt(this.listedCount);

            for (int chunk = 0; chunk < this.listed.length; chunk++) {
                if (!this.listed[chunk]) {
                    continue;
                }

                int firstCell = chunk * CHUNK_CELLS;
                int lastCell = firstCell + this.getChunkLength(chunk);

                writer.writeInt(chunk);

                for (int cell = firstCell; cell < lastCell; cell++) {
                    writer.writeInt(this.layer.readCell(cell));
                }
            }
        }

        /**
         * Reads the listed chunks back after every listed chunk is reverted; a layer of the game's own state reads nothing.
         *
         * @return the range of the reverted and read cells as {@link #revert()} gives it
         */
        long readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
            if (this.gameState) {
                return -1L;
            }

            long range = this.revert();
            int chunkCount = reader.readInt();

            if (chunkCount < 0 || chunkCount > this.listed.length) {
                throw Exceptions.newIOException("The terrain snapshot lists {0} chunks of {1} in the layer {2}.",
                                                chunkCount, this.listed.length, this.key);
            }

            for (int index = 0; index < chunkCount; index++) {
                int chunk = reader.readInt();

                if (chunk < 0 || chunk >= this.listed.length || this.listed[chunk]) {
                    throw Exceptions.newIOException("The terrain snapshot holds the chunk {0} of the layer {1} again or outside it.",
                                                    chunk, this.key);
                }

                int firstCell = chunk * CHUNK_CELLS;
                int lastCell = firstCell + this.getChunkLength(chunk);

                for (int cell = firstCell; cell < lastCell; cell++) {
                    int value = reader.readInt();

                    if (value < 0 || value > this.layer.getMaximumValue()) {
                        throw Exceptions.newIOException("The terrain snapshot holds the value {0} in the layer {1}.", value, this.key);
                    }

                    this.set(cell, value);
                }

                range = this.widen(range, chunk);
            }

            return range;
        }
    }

    private static @NotNull TerrainLayer requireLayer(@NotNull TerrainGrid terrain, @NotNull TerrainLayerKey key) {
        TerrainLayer layer = terrain.findLayer(key);

        if (layer == null) {
            throw Exceptions.newIllegalStateException("The terrain has no layer {0}.", key);
        }

        return layer;
    }

    private static @NotNull TerrainLayer createEmptyLayer(@NotNull TerrainGrid terrain, @NotNull TerrainLayerKey key) {
        GridTopology grid = key.getGrid() == TerrainLayerKey.Grid.TILES ? terrain.getTileGrid() : terrain.getWalkGrid();

        return new TerrainLayer(grid, key.getMaximumValue());
    }


    private final @NotNull TerrainGrid mapTerrain;

    private final @NotNull List<@NotNull TerrainLayerKey> keys;
    private final @NotNull LayerChanges @NotNull [] layers;

    private final @NotNull LayerChanges buildability;
    private final @NotNull LayerChanges elevations;

    private final @NotNull List<@NotNull MovementLayer> movementLayers;
    private final @NotNull LayerChanges @NotNull [] passabilities;

    private final @NotNull List<@NotNull TerrainChangeListener> listeners;
    private int changeCount;

    private final @NotNull StateHash chunkHash;

    /**
     * Creates a {@link GameTerrain} instance with copies of the layers of a map's terrain and no change. The game creates its terrain.
     *
     * @param mapTerrain the sealed terrain of the game's map
     * @throws IllegalArgumentException if the map's terrain is not sealed
     */
    @ApiStatus.Internal
    public GameTerrain(@NotNull TerrainGrid mapTerrain) {
        this(mapTerrain, List.of());
    }

    /**
     * Creates a {@link GameTerrain} instance with copies of the layers of a map's terrain, the layers of the game definition the map lacks
     * ({@code 0} in every cell) and no change. The game creates its terrain.
     *
     * @param mapTerrain the sealed terrain of the game's map
     * @param gameLayers the layers of the game definition, in registration order
     * @throws IllegalArgumentException if the map's terrain is not sealed
     */
    @ApiStatus.Internal
    public GameTerrain(@NotNull TerrainGrid mapTerrain, @NotNull List<@NotNull TerrainLayerKey> gameLayers) {
        this(mapTerrain, gameLayers, Map.of());
    }

    /**
     * Creates a {@link GameTerrain} instance with the layers of a map's terrain and the layers of the game definition the map lacks
     * ({@code 0} in every cell): copies, or layers over the game's storage. The game creates its terrain.
     *
     * @param mapTerrain the sealed terrain of the game's map
     * @param gameLayers the layers of the game definition, in registration order
     * @param storages   the game's storage of each layer that lives there, by layer key
     * @throws IllegalArgumentException if the map's terrain is not sealed
     */
    @ApiStatus.Internal
    public GameTerrain(@NotNull TerrainGrid mapTerrain, @NotNull List<@NotNull TerrainLayerKey> gameLayers,
                       @NotNull Map<@NotNull TerrainLayerKey, @NotNull TerrainStorage> storages) {
        if (!mapTerrain.isSealed()) {
            throw Exceptions.newIllegalArgumentException("The terrain of a game copies a sealed map terrain.");
        }

        List<TerrainLayerKey> layerKeys = new ArrayList<>(mapTerrain.getLayerKeys());
        List<LayerChanges> layerChanges = new ArrayList<>(layerKeys.size() + gameLayers.size());

        for (TerrainLayerKey key : layerKeys) {
            layerChanges.add(new LayerChanges(key, requireLayer(mapTerrain, key), storages.get(key)));
        }

        for (TerrainLayerKey key : gameLayers) {
            if (!layerKeys.contains(key)) {
                layerKeys.add(key);
                layerChanges.add(new LayerChanges(key, createEmptyLayer(mapTerrain, key), storages.get(key)));
            }
        }

        this.mapTerrain = mapTerrain;

        this.keys   = List.copyOf(layerKeys);
        this.layers = layerChanges.toArray(new LayerChanges[0]);

        this.buildability = this.layers[this.keys.indexOf(TerrainLayerKey.BUILDABILITY)];
        this.elevations   = this.layers[this.keys.indexOf(TerrainLayerKey.ELEVATION)];

        this.movementLayers = mapTerrain.getMovementLayers();
        this.passabilities  = new LayerChanges[this.movementLayers.size()];

        for (int index = 0; index < this.passabilities.length; index++) {
            TerrainLayerKey key = mapTerrain.findPassabilityKey(this.movementLayers.get(index));

            this.passabilities[index] = this.layers[this.keys.indexOf(key)];
        }

        this.listeners   = new ArrayList<>();
        this.changeCount = 0;

        this.chunkHash = new StateHash();
    }

    /**
     * @return the sealed terrain of the map, as it was loaded
     */
    public @NotNull TerrainGrid getMapTerrain() {
        return this.mapTerrain;
    }

    /**
     * @return the grid of the tiles over the world plane, the map's topology
     */
    public @NotNull GridTopology getTileGrid() {
        return this.mapTerrain.getTileGrid();
    }

    /**
     * @return the grid of the walk cells over the world plane
     */
    public @NotNull GridTopology getWalkGrid() {
        return this.mapTerrain.getWalkGrid();
    }

    /**
     * @return the keys of every layer of the game: those of the map's terrain in its order, then the game definition's layers the map lacks
     */
    public @NotNull List<@NotNull TerrainLayerKey> getLayerKeys() {
        return this.keys;
    }

    /**
     * @return the game's layer over the tiles that is {@code 1} where a tile takes buildings, sealed: it changes through {@link #setBuildable}
     */
    public @NotNull TerrainLayer getBuildability() {
        return this.buildability.layer;
    }

    /**
     * @return the game's layer over the walk cells that holds their elevations, sealed: it changes through {@link #setElevation}
     */
    public @NotNull TerrainLayer getElevations() {
        return this.elevations.layer;
    }

    /**
     * @return the movement layers the terrain has passability for, in the order of the map's terrain
     */
    public @NotNull List<@NotNull MovementLayer> getMovementLayers() {
        return this.movementLayers;
    }

    /**
     * @return the number of changes and restores since the game was created; a system that derives data from the terrain recomputes it when the count differs from the one it saw
     */
    public int getChangeCount() {
        return this.changeCount;
    }


    /**
     * Checks whether a layer lives in storage the game supplies ({@link TerrainStorage}).
     *
     * @param key the layer key
     * @return {@code true} if the game's layer of the key reads and writes the game's storage, {@code false} if the terrain holds it or has no layer of the key
     */
    public boolean isInGameStorage(@NotNull TerrainLayerKey key) {
        LayerChanges changes = this.findChanges(key);

        return changes != null && changes.layer.findStorage() != null;
    }

    /**
     * Finds the game's layer of a key.
     *
     * @param key the layer key
     * @return the layer, sealed: it changes through this terrain; or {@code null} if the game has no layer of the key
     */
    public @Nullable TerrainLayer findLayer(@NotNull TerrainLayerKey key) {
        LayerChanges changes = this.findChanges(key);

        return changes != null ? changes.layer : null;
    }

    /**
     * Returns the game's layer of a key.
     *
     * @param key the layer key
     * @return the layer, sealed: it changes through this terrain
     * @throws IllegalArgumentException if the game has no layer of the key
     */
    public @NotNull TerrainLayer getLayer(@NotNull TerrainLayerKey key) {
        return this.requireChanges(key).layer;
    }

    /**
     * Reads the value of a cell of a layer.
     *
     * @param key    the layer key
     * @param column the column of the cell
     * @param row    the row of the cell
     * @return the value, {@code 0} for a cell outside the grid
     * @throws IllegalArgumentException if the game has no layer of the key
     */
    public int get(@NotNull TerrainLayerKey key, int column, int row) {
        return this.requireChanges(key).layer.get(column, row);
    }

    /**
     * Finds the game's passability of a movement layer.
     *
     * @param layer the movement layer
     * @return the layer over the walk cells that is {@code 1} where the units of the movement layer pass, sealed: it changes through {@link #setPassable}; or {@code null} if the terrain has no passability for the movement layer and its units pass nowhere
     */
    public @Nullable TerrainLayer findPassability(@NotNull MovementLayer layer) {
        int index = this.movementLayers.indexOf(layer);

        return index >= 0 ? this.passabilities[index].layer : null;
    }

    /**
     * Checks whether the units of a movement layer pass a walk cell.
     *
     * @param layer  the movement layer
     * @param column the column of the walk cell
     * @param row    the row of the walk cell
     * @return {@code true} if the walk cell is passable for the layer, {@code false} otherwise
     */
    public boolean isPassable(@NotNull MovementLayer layer, int column, int row) {
        TerrainLayer passability = this.findPassability(layer);

        return passability != null && passability.isSet(column, row);
    }

    /**
     * Checks whether a tile takes buildings.
     *
     * @param column the column of the tile
     * @param row    the row of the tile
     * @return {@code true} if the tile is buildable, {@code false} otherwise
     */
    public boolean isBuildable(int column, int row) {
        return this.buildability.layer.isSet(column, row);
    }

    /**
     * Reads the elevation of a walk cell.
     *
     * @param column the column of the walk cell
     * @param row    the row of the walk cell
     * @return the elevation level, {@code 0} for the lowest ground
     */
    public int getElevation(int column, int row) {
        return this.elevations.layer.get(column, row);
    }

    /**
     * Adds a listener of the changes, such as the presentation's; the game subscribes its systems that are listeners when it is created. Called
     * in the order they were added.
     *
     * @param listener the listener
     */
    public void addListener(@NotNull TerrainChangeListener listener) {
        this.listeners.add(listener);
    }

    /**
     * Removes a listener that {@link #addListener} added.
     *
     * @param listener the listener
     */
    public void removeListener(@NotNull TerrainChangeListener listener) {
        this.listeners.remove(listener);
    }


    /**
     * Sets the value of one cell of a layer.
     *
     * @param key    the layer key
     * @param column the column of the cell
     * @param row    the row of the cell
     * @param value  the value, {@code 0} up to the largest value of the layer
     * @throws IllegalArgumentException  if the game has no layer of the key or the value is outside its range
     * @throws IndexOutOfBoundsException if the cell is outside the grid
     */
    public void set(@NotNull TerrainLayerKey key, int column, int row, int value) {
        this.set(this.requireChanges(key), column, row, value);
    }

    /**
     * Sets every cell of a rectangle of a layer to one value.
     *
     * @param key         the layer key
     * @param column      the first column of the rectangle
     * @param row         the first row of the rectangle
     * @param columnCount the number of columns, at least {@code 1}
     * @param rowCount    the number of rows, at least {@code 1}
     * @param value       the value, {@code 0} up to the largest value of the layer
     * @throws IllegalArgumentException  if the game has no layer of the key, the size is not positive or the value is outside its range
     * @throws IndexOutOfBoundsException if the rectangle reaches outside the grid
     */
    public void fill(@NotNull TerrainLayerKey key, int column, int row, int columnCount, int rowCount, int value) {
        LayerChanges changes = this.requireChanges(key);
        GridTopology grid = changes.layer.getGrid();

        if (columnCount < 1 || rowCount < 1) {
            throw Exceptions.newIllegalArgumentException("A terrain rectangle of {0}x{1} cells is empty.", columnCount, rowCount);
        }

        int lastColumn = column + columnCount - 1;
        int lastRow = row + rowCount - 1;

        changes.layer.findCell(column, row, value);
        changes.layer.findCell(lastColumn, lastRow, value);

        for (int cellRow = row; cellRow <= lastRow; cellRow++) {
            int rowStart = cellRow * grid.getColumnCount();

            for (int cellColumn = column; cellColumn <= lastColumn; cellColumn++) {
                changes.set(rowStart + cellColumn, value);
            }
        }

        this.announce(changes.key, column, row, lastColumn, lastRow);
    }

    /**
     * Sets a set of cells of a layer to one value, such as the cells a spreading ground reaches in one step.
     *
     * @param key     the layer key
     * @param columns the columns of the cells
     * @param rows    the rows of the cells, in the order of the columns
     * @param count   the number of cells, the first entries of both arrays
     * @param value   the value, {@code 0} up to the largest value of the layer
     * @throws IllegalArgumentException  if the game has no layer of the key or the value is outside its range
     * @throws IndexOutOfBoundsException if a cell is outside the grid or the count exceeds an array
     */
    public void setCells(@NotNull TerrainLayerKey key, int @NotNull [] columns, int @NotNull [] rows, int count, int value) {
        LayerChanges changes = this.requireChanges(key);

        if (count == 0) {
            return;
        }

        int firstColumn = Integer.MAX_VALUE;
        int firstRow = Integer.MAX_VALUE;
        int lastColumn = Integer.MIN_VALUE;
        int lastRow = Integer.MIN_VALUE;

        for (int index = 0; index < count; index++) {
            changes.layer.findCell(columns[index], rows[index], value);
        }

        for (int index = 0; index < count; index++) {
            int column = columns[index];
            int row = rows[index];

            changes.set(row * changes.layer.getGrid().getColumnCount() + column, value);

            firstColumn = Math.min(firstColumn, column);
            firstRow    = Math.min(firstRow, row);
            lastColumn  = Math.max(lastColumn, column);
            lastRow     = Math.max(lastRow, row);
        }

        this.announce(changes.key, firstColumn, firstRow, lastColumn, lastRow);
    }

    /**
     * Sets every cell of a layer to one value.
     *
     * @param key   the layer key
     * @param value the value, {@code 0} up to the largest value of the layer
     * @throws IllegalArgumentException if the game has no layer of the key or the value is outside its range
     */
    public void fillLayer(@NotNull TerrainLayerKey key, int value) {
        GridTopology grid = this.requireChanges(key).layer.getGrid();

        this.fill(key, 0, 0, grid.getColumnCount(), grid.getRowCount(), value);
    }

    /**
     * Sets whether the units of a movement layer pass a walk cell.
     *
     * @param layer    the movement layer, one the map's terrain has passability for
     * @param column   the column of the walk cell
     * @param row      the row of the walk cell
     * @param passable whether the walk cell is passable for the layer
     * @throws IllegalArgumentException  if the terrain has no passability for the movement layer
     * @throws IndexOutOfBoundsException if the walk cell is outside the map
     */
    public void setPassable(@NotNull MovementLayer layer, int column, int row, boolean passable) {
        int index = this.movementLayers.indexOf(layer);

        if (index < 0) {
            throw Exceptions.newIllegalArgumentException("The terrain has no passability of the movement layer {0}.", layer);
        }

        this.set(this.passabilities[index], column, row, passable ? 1 : 0);
    }

    /**
     * Sets whether a tile takes buildings.
     *
     * @param column    the column of the tile
     * @param row       the row of the tile
     * @param buildable whether the tile is buildable
     * @throws IndexOutOfBoundsException if the tile is outside the map
     */
    public void setBuildable(int column, int row, boolean buildable) {
        this.set(this.buildability, column, row, buildable ? 1 : 0);
    }

    /**
     * Sets the elevation of a walk cell.
     *
     * @param column    the column of the walk cell
     * @param row       the row of the walk cell
     * @param elevation the elevation level, {@code 0} up to {@value TerrainLayer#MAXIMUM_VALUE}
     * @throws IndexOutOfBoundsException if the walk cell is outside the map
     * @throws IllegalArgumentException  if the elevation is outside its range
     */
    public void setElevation(int column, int row, int elevation) {
        this.set(this.elevations, column, row, elevation);
    }

    /**
     * Reports a change of a layer in the game's storage that the game's own code wrote, not this terrain: lists the chunks of the cells for the
     * state hash and the snapshot (unless the storage is game state of its own), counts one change and lets the listeners hear it. The game
     * reports a restore of a storage of its own state the same way.
     *
     * @param key         the layer key
     * @param firstColumn the first column of the rectangle that holds the changed cells
     * @param firstRow    the first row of the rectangle
     * @param lastColumn  the last column of the rectangle, inclusive
     * @param lastRow     the last row of the rectangle, inclusive
     * @throws IllegalArgumentException  if the game has no layer of the key, the layer does not live in the game's storage or the rectangle is empty
     * @throws IndexOutOfBoundsException if the rectangle reaches outside the grid
     */
    public void reportChange(@NotNull TerrainLayerKey key, int firstColumn, int firstRow, int lastColumn, int lastRow) {
        LayerChanges changes = this.requireChanges(key);
        GridTopology grid = changes.layer.getGrid();

        if (changes.layer.findStorage() == null) {
            throw Exceptions.newIllegalArgumentException("The terrain layer {0} does not live in the game's storage; it changes through the terrain.",
                                                         key);
        }

        if (lastColumn < firstColumn || lastRow < firstRow) {
            throw Exceptions.newIllegalArgumentException("A terrain rectangle from {0}, {1} to {2}, {3} is empty.",
                                                         firstColumn, firstRow, lastColumn, lastRow);
        }

        if (!grid.contains(firstColumn, firstRow) || !grid.contains(lastColumn, lastRow)) {
            throw Exceptions.newIndexOutOfBoundsException("The terrain rectangle from {0}, {1} to {2}, {3} reaches outside the layer.",
                                                          firstColumn, firstRow, lastColumn, lastRow);
        }

        for (int row = firstRow; row <= lastRow; row++) {
            int rowStart = row * grid.getColumnCount();

            changes.listCells(rowStart + firstColumn, rowStart + lastColumn);
        }

        this.announce(key, firstColumn, firstRow, lastColumn, lastRow);
    }

    /**
     * Mixes this part of the simulation state into the hash: for every layer in the order of {@link #getLayerKeys()} but those in a storage of
     * the game's own state, the number of listed chunks, then each listed chunk in ascending order with the digest of its cells.
     *
     * @param hash the hash being computed
     */
    @Override
    public void contributeStateHash(@NotNull StateHash hash) {
        for (LayerChanges changes : this.layers) {
            changes.contributeStateHash(hash, this.chunkHash);
        }
    }

    /**
     * Writes this part of the simulation state: for every layer in the order of the state hash, the listed chunks with their cells.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        for (LayerChanges changes : this.layers) {
            changes.writeSnapshot(writer);
        }
    }

    /**
     * Reads this part of the simulation state back, replacing the current values: every listed chunk of a layer is put back to the map's
     * values, then the snapshot's chunks are read, through the game's storage for a layer that lives there. The listeners hear each layer whose
     * cells were put back or read; the change count grows by one. A layer in a storage of the game's own state is left to the game.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early or holds a chunk outside a layer or a value outside its range
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        for (LayerChanges changes : this.layers) {
            long range = changes.readSnapshot(reader);

            if (range >= 0) {
                int cellCount = changes.layer.getCellCount();
                int columnCount = changes.layer.getGrid().getColumnCount();

                this.notifyListeners(changes.key, 0, (int) (range / cellCount) / columnCount,
                                     columnCount - 1, (int) (range % cellCount) / columnCount);
            }
        }

        this.changeCount++;
    }

    private @Nullable LayerChanges findChanges(@NotNull TerrainLayerKey key) {
        for (LayerChanges changes : this.layers) {
            if (changes.key == key) {
                return changes;
            }
        }

        return null;
    }

    private @NotNull LayerChanges requireChanges(@NotNull TerrainLayerKey key) {
        LayerChanges changes = this.findChanges(key);

        if (changes == null) {
            throw Exceptions.newIllegalArgumentException("The game terrain has no layer {0}.", key);
        }

        return changes;
    }

    private void set(@NotNull LayerChanges changes, int column, int row, int value) {
        changes.set(changes.layer.findCell(column, row, value), value);

        this.announce(changes.key, column, row, column, row);
    }

    /**
     * Counts one change and lets the listeners hear it.
     */
    private void announce(@NotNull TerrainLayerKey key, int firstColumn, int firstRow, int lastColumn, int lastRow) {
        this.changeCount++;

        this.notifyListeners(key, firstColumn, firstRow, lastColumn, lastRow);
    }

    private void notifyListeners(@NotNull TerrainLayerKey key, int firstColumn, int firstRow, int lastColumn, int lastRow) {
        for (int index = 0; index < this.listeners.size(); index++) {
            this.listeners.get(index).onTerrainChanged(key, firstColumn, firstRow, lastColumn, lastRow);
        }
    }
}
