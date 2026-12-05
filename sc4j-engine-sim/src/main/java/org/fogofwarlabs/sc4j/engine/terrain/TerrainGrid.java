package org.fogofwarlabs.sc4j.engine.terrain;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.type.MovementLayer;
import org.fogofwarlabs.sc4j.engine.map.grid.GridTopology;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Holds the terrain of a map as layers over two grids of the same world plane: the tile grid, the map's topology, whose cells take buildings,
 * and the finer walk grid, whose cells units stand on. Every layer has a key ({@link TerrainLayerKey}). The engine layers are the buildability of
 * every tile ({@link #getBuildability()}), the elevation of every walk cell ({@link #getElevations()}, {@code 0} for the lowest ground; a higher
 * level hides the lower ones from sight), the tile every tile cell shows ({@link TerrainLayerKey#TILE}) and, for every movement layer the map names,
 * the passability of every walk cell for the units of that layer ({@link #findPassability}): ground units pass over land, naval units over water.
 * A game's own layers ({@link #addLayer}) follow, such as ground a map starts with that spreads under buildings. A movement layer the terrain
 * has no passability for passes no walk cell; a movement layer without pathing ({@code MovementLayerProperties.PATHING}), such as the air,
 * ignores the terrain.
 * <p>
 * A new terrain passes no cell, takes no building and is at elevation {@code 0} everywhere until the map loader fills it. The systems find a cell
 * through the grids ({@link #getTileGrid()}, {@link #getWalkGrid()}), so the cell layout is stated in one place.
 * <p>
 * A loaded map is shared by every game of it, so its terrain is sealed when the map is built ({@link #seal()},
 * {@link org.fogofwarlabs.sc4j.engine.map.MapModel.Builder#build()}): every later set fails. A game that changes its terrain while it runs changes
 * its own copy ({@link GameTerrain}, {@link org.fogofwarlabs.sc4j.engine.game.Game#getTerrain()}).
 * <p>
 * Determinism contract: the queries change nothing and allocate nothing. A cell outside the map passes nothing, takes no building and is at
 * elevation {@code 0}.
 */
public final class TerrainGrid {
    private final @NotNull GridTopology tileGrid;
    private final @NotNull GridTopology walkGrid;

    private final @NotNull TerrainLayer buildability;
    private final @NotNull TerrainLayer elevations;

    private final @NotNull List<@NotNull MovementLayer> movementLayers;
    private final @NotNull List<@NotNull TerrainLayerKey> passabilityKeys;

    private final @NotNull List<@NotNull TerrainLayerKey> layerKeys;
    private final @NotNull List<@NotNull TerrainLayer> layers;

    private boolean sealed;

    /**
     * Creates a {@link TerrainGrid} instance that passes no walk cell, takes no building and is at elevation {@code 0} everywhere.
     *
     * @param tileGrid the grid of the tiles, the map's topology
     * @param walkGrid the grid of the walk cells, over the same world plane
     * @throws IllegalArgumentException if the grids cover world planes of different sizes
     */
    public TerrainGrid(@NotNull GridTopology tileGrid, @NotNull GridTopology walkGrid) {
        if (tileGrid.getWorldWidth() != walkGrid.getWorldWidth() || tileGrid.getWorldHeight() != walkGrid.getWorldHeight()) {
            throw Exceptions.newIllegalArgumentException("The tile grid of {0}x{1} and the walk grid of {2}x{3} world units differ.",
                                                         tileGrid.getWorldWidth(), tileGrid.getWorldHeight(),
                                                         walkGrid.getWorldWidth(), walkGrid.getWorldHeight());
        }

        this.tileGrid = tileGrid;
        this.walkGrid = walkGrid;

        this.buildability = new TerrainLayer(tileGrid, TerrainLayerKey.BUILDABILITY.getMaximumValue());
        this.elevations   = new TerrainLayer(walkGrid, TerrainLayerKey.ELEVATION.getMaximumValue());

        this.movementLayers  = new ArrayList<>();
        this.passabilityKeys = new ArrayList<>();

        this.layerKeys = new ArrayList<>(List.of(TerrainLayerKey.BUILDABILITY, TerrainLayerKey.ELEVATION));
        this.layers    = new ArrayList<>(List.of(this.buildability, this.elevations));

        this.sealed = false;

        this.addLayer(TerrainLayerKey.TILE);
    }

    /**
     * @return the grid of the tiles over the world plane, the map's topology
     */
    public @NotNull GridTopology getTileGrid() {
        return this.tileGrid;
    }

    /**
     * @return the grid of the walk cells over the world plane
     */
    public @NotNull GridTopology getWalkGrid() {
        return this.walkGrid;
    }

    /**
     * @return the layer over the tiles that is {@code 1} where a tile takes buildings
     */
    public @NotNull TerrainLayer getBuildability() {
        return this.buildability;
    }

    /**
     * @return the layer over the walk cells that holds their elevations
     */
    public @NotNull TerrainLayer getElevations() {
        return this.elevations;
    }

    /**
     * @return the movement layers the terrain has passability for, in the order they were first set
     */
    public @NotNull List<@NotNull MovementLayer> getMovementLayers() {
        return List.copyOf(this.movementLayers);
    }

    /**
     * @return the keys of every layer in the order they were added: the buildability, the elevations, the tiles, then the passabilities and the game's layers in the order they were first set or added
     */
    public @NotNull List<@NotNull TerrainLayerKey> getLayerKeys() {
        return List.copyOf(this.layerKeys);
    }

    /**
     * @return {@code true} if the terrain is sealed and every set fails, {@code false} otherwise
     */
    public boolean isSealed() {
        return this.sealed;
    }


    /**
     * Finds the layer of a key.
     *
     * @param key the layer key
     * @return the layer, or {@code null} if the terrain has no layer of the key
     */
    public @Nullable TerrainLayer findLayer(@NotNull TerrainLayerKey key) {
        int index = this.layerKeys.indexOf(key);

        return index >= 0 ? this.layers.get(index) : null;
    }

    /**
     * Adds a layer of a game's own, {@code 0} in every cell until the map loader sets its cells; adding a layer the terrain has returns it.
     *
     * @param key the layer key
     * @return the layer of the key
     * @throws IllegalStateException if the terrain is sealed and has no layer of the key
     */
    public @NotNull TerrainLayer addLayer(@NotNull TerrainLayerKey key) {
        TerrainLayer existing = this.findLayer(key);

        if (existing != null) {
            return existing;
        }

        if (this.sealed) {
            throw Exceptions.newIllegalStateException("The terrain is sealed; the layer {0} cannot be added.", key);
        }

        GridTopology grid = key.getGrid() == TerrainLayerKey.Grid.TILES ? this.tileGrid : this.walkGrid;
        TerrainLayer layer = new TerrainLayer(grid, key.getMaximumValue());

        this.layerKeys.add(key);
        this.layers.add(layer);

        return layer;
    }

    /**
     * Finds the key of the passability of a movement layer.
     *
     * @param layer the movement layer
     * @return the key of the passability layer, or {@code null} if the terrain has no passability for the movement layer
     */
    public @Nullable TerrainLayerKey findPassabilityKey(@NotNull MovementLayer layer) {
        int index = this.movementLayers.indexOf(layer);

        return index >= 0 ? this.passabilityKeys.get(index) : null;
    }

    /**
     * Finds the passability of a movement layer.
     *
     * @param layer the movement layer
     * @return the layer over the walk cells that is {@code 1} where the units of the movement layer pass, or {@code null} if the terrain has no passability for it and they pass nowhere
     */
    public @Nullable TerrainLayer findPassability(@NotNull MovementLayer layer) {
        TerrainLayerKey key = this.findPassabilityKey(layer);

        return key != null ? this.findLayer(key) : null;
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
     * Sets whether the units of a movement layer pass a walk cell; the first call for a movement layer adds its passability, passable nowhere.
     *
     * @param layer    the movement layer
     * @param column   the column of the walk cell
     * @param row      the row of the walk cell
     * @param passable whether the walk cell is passable for the layer
     * @throws IndexOutOfBoundsException if the walk cell is outside the map
     * @throws IllegalStateException     if the terrain is sealed
     */
    public void setPassable(@NotNull MovementLayer layer, int column, int row, boolean passable) {
        if (this.sealed) {
            throw Exceptions.newIllegalStateException("The terrain is sealed; the passability of {0} cannot be set.", layer);
        }

        TerrainLayer passability = this.findPassability(layer);

        if (passability == null) {
            TerrainLayerKey key = TerrainLayerKey.ofPassability(layer);

            this.movementLayers.add(layer);
            this.passabilityKeys.add(key);

            passability = this.addLayer(key);
        }

        passability.set(column, row, passable ? 1 : 0);
    }

    /**
     * Checks whether a tile takes buildings.
     *
     * @param column the column of the tile
     * @param row    the row of the tile
     * @return {@code true} if the tile is buildable, {@code false} otherwise
     */
    public boolean isBuildable(int column, int row) {
        return this.buildability.isSet(column, row);
    }

    /**
     * Sets whether a tile takes buildings.
     *
     * @param column    the column of the tile
     * @param row       the row of the tile
     * @param buildable whether the tile is buildable
     * @throws IndexOutOfBoundsException if the tile is outside the map
     * @throws IllegalStateException     if the terrain is sealed
     */
    public void setBuildable(int column, int row, boolean buildable) {
        this.buildability.set(column, row, buildable ? 1 : 0);
    }

    /**
     * Reads the elevation of a walk cell.
     *
     * @param column the column of the walk cell
     * @param row    the row of the walk cell
     * @return the elevation level, {@code 0} for the lowest ground
     */
    public int getElevation(int column, int row) {
        return this.elevations.get(column, row);
    }

    /**
     * Sets the elevation of a walk cell.
     *
     * @param column    the column of the walk cell
     * @param row       the row of the walk cell
     * @param elevation the elevation level, {@code 0} up to {@value TerrainLayer#MAXIMUM_VALUE}
     * @throws IndexOutOfBoundsException if the walk cell is outside the map
     * @throws IllegalArgumentException  if the elevation is outside its range
     * @throws IllegalStateException     if the terrain is sealed
     */
    public void setElevation(int column, int row, int elevation) {
        this.elevations.set(column, row, elevation);
    }

    /**
     * Seals the terrain and its layers once the map is loaded: every later set fails. Sealing again has no effect.
     */
    public void seal() {
        this.sealed = true;

        for (TerrainLayer layer : this.layers) {
            layer.seal();
        }
    }
}
