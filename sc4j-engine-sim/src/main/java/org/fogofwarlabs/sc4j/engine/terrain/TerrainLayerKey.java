package org.fogofwarlabs.sc4j.engine.terrain;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.type.MovementLayer;
import org.fogofwarlabs.sc4j.engine.game.GameDefinition;
import org.jetbrains.annotations.NotNull;

import java.util.Collections;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;

/**
 * Names one layer of a terrain with the grid its cells lie on and the largest value a cell holds. A game declares its own keys as constants and
 * registers them in its definition ({@link GameDefinition.Builder#addTerrainLayer}). Every terrain has the
 * engine layers {@link #BUILDABILITY}, {@link #ELEVATION}, {@link #TILE} and one passability layer per movement layer ({@link #ofPassability});
 * the terrain of a map that stores final tiles has the engine layer {@link #FINAL_TILE} as well. Keys compare by identity.
 */
public final class TerrainLayerKey {
    /**
     * The largest value a cell of any layer holds.
     */
    public static final int LARGEST_MAXIMUM_VALUE = 0xFFFF;

    /**
     * The pattern of a layer name: letters, digits, {@code _}, {@code -}, {@code .}, {@code :} and {@code /}.
     */
    private static final @NotNull Pattern NAME_PATTERN = Pattern.compile("[A-Za-z0-9_.:/-]+");
    /**
     * The start of the name of a passability layer, before the content id of its movement layer.
     */
    private static final @NotNull String PASSABILITY_PREFIX = "sc4j.passability.";

    /**
     * The layer over the tiles that is {@code 1} where a tile takes buildings.
     */
    public static final @NotNull TerrainLayerKey BUILDABILITY = new TerrainLayerKey("sc4j.buildability", Grid.TILES, 1);
    /**
     * The layer over the walk cells that holds their elevations, {@code 0} for the lowest ground.
     */
    public static final @NotNull TerrainLayerKey ELEVATION = new TerrainLayerKey("sc4j.elevation", Grid.WALK_CELLS, TerrainLayer.MAXIMUM_VALUE);
    /**
     * The layer over the tiles that holds what the map format fills: the tile code of each cell on an engine JSON map, or a game's final tiles.
     */
    public static final @NotNull TerrainLayerKey TILE = new TerrainLayerKey("sc4j.tile", Grid.TILES, LARGEST_MAXIMUM_VALUE);
    /**
     * The layer over the tiles that holds the final tile of each cell, the index of its picture in the tileset with its variant and boundary
     * included ({@link BoundaryTileSelector}). A terrain has the layer only if its map stores final tiles, such as an engine JSON map with the
     * field {@code terrain.tiles}, or its game adds it.
     */
    public static final @NotNull TerrainLayerKey FINAL_TILE = new TerrainLayerKey("sc4j.final-tile", Grid.TILES, LARGEST_MAXIMUM_VALUE);

    /**
     * The passability layers by their names.
     */
    private static final @NotNull Map<@NotNull String, @NotNull TerrainLayerKey> PASSABILITY_KEYS = Collections.synchronizedMap(new TreeMap<>());

    /**
     * The grids a layer's cells lie on.
     */
    public enum Grid {
        /**
         * The tile grid, the map's topology, whose cells take buildings.
         */
        TILES,
        /**
         * The finer walk grid, whose cells units stand on.
         */
        WALK_CELLS
    }

    /**
     * Returns the key of the passability of a movement layer: the layer over the walk cells that is {@code 1} where the units of the movement
     * layer pass. Movement layers of the same content id share one key.
     *
     * @param layer the movement layer
     * @return the key
     */
    public static @NotNull TerrainLayerKey ofPassability(@NotNull MovementLayer layer) {
        return PASSABILITY_KEYS.computeIfAbsent(PASSABILITY_PREFIX + layer.getId(), name -> new TerrainLayerKey(name, Grid.WALK_CELLS, 1));
    }


    private final @NotNull String name;
    private final @NotNull Grid grid;
    private final int maximumValue;

    /**
     * Creates a {@link TerrainLayerKey} instance.
     *
     * @param name         the name in diagnostics
     * @param grid         the grid the layer's cells lie on
     * @param maximumValue the largest value a cell holds, {@code 1} up to {@link #LARGEST_MAXIMUM_VALUE}
     * @throws IllegalArgumentException if the name is not a valid layer name or the maximum value is out of range
     */
    public TerrainLayerKey(@NotNull String name, @NotNull Grid grid, int maximumValue) {
        if (!NAME_PATTERN.matcher(name).matches()) {
            throw Exceptions.newIllegalArgumentException("Invalid terrain layer name: {0}", name);
        }

        if (maximumValue < 1 || maximumValue > LARGEST_MAXIMUM_VALUE) {
            throw Exceptions.newIllegalArgumentException("The largest value of the terrain layer {0} must be 1..{1}: {2}",
                                                         name, LARGEST_MAXIMUM_VALUE, maximumValue);
        }

        this.name         = name;
        this.grid         = grid;
        this.maximumValue = maximumValue;
    }

    /**
     * @return the name in diagnostics
     */
    public @NotNull String getName() {
        return this.name;
    }

    /**
     * @return the grid the layer's cells lie on
     */
    public @NotNull Grid getGrid() {
        return this.grid;
    }

    /**
     * @return the largest value a cell holds
     */
    public int getMaximumValue() {
        return this.maximumValue;
    }


    /**
     * @return the layer name, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        return this.name;
    }
}
