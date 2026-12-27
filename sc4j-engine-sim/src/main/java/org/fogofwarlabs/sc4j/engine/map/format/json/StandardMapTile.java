package org.fogofwarlabs.sc4j.engine.map.format.json;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.type.MovementLayer;
import org.fogofwarlabs.sc4j.engine.terrain.TerrainLayer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Objects;

/**
 * Holds the terrain a tile code of the legend of the engine map format gives its tiles ({@link StandardMapData#getLegend()}): the movement
 * layers whose units pass its walk cells, whether it takes buildings and the elevation of its walk cells.
 */
public final class StandardMapTile {
    private final @NotNull List<@NotNull MovementLayer> passableLayers;
    private final boolean buildable;
    private final int elevation;

    /**
     * Creates a {@link StandardMapTile} instance.
     *
     * @param passableLayers the movement layers whose units pass the tile, copied
     * @param buildable      whether the tile takes buildings
     * @param elevation      the elevation of the tile's walk cells, {@code 0} up to {@value TerrainLayer#MAXIMUM_VALUE}
     * @throws IllegalArgumentException if the elevation is outside its range
     */
    public StandardMapTile(@NotNull List<@NotNull MovementLayer> passableLayers, boolean buildable, int elevation) {
        if (elevation < 0 || elevation > TerrainLayer.MAXIMUM_VALUE) {
            throw Exceptions.newIllegalArgumentException("The elevation {0} lies outside 0 to {1}.", elevation, TerrainLayer.MAXIMUM_VALUE);
        }

        this.passableLayers = List.copyOf(passableLayers);
        this.buildable      = buildable;
        this.elevation      = elevation;
    }

    /**
     * @return the movement layers whose units pass the tile, unmodifiable
     */
    public @NotNull List<@NotNull MovementLayer> getPassableLayers() {
        return this.passableLayers;
    }

    /**
     * @return {@code true} if the tile takes buildings, {@code false} otherwise
     */
    public boolean isBuildable() {
        return this.buildable;
    }

    /**
     * @return the elevation of the tile's walk cells
     */
    public int getElevation() {
        return this.elevation;
    }


    /**
     * @param object the other object
     * @return {@code true} if the other object is a tile of the same movement layers in the same order, buildability and elevation,
     *         {@code false} otherwise
     */
    @Override
    public boolean equals(@Nullable Object object) {
        return object instanceof StandardMapTile other && other.passableLayers.equals(this.passableLayers) && other.buildable == this.buildable &&
               other.elevation == this.elevation;
    }

    /**
     * @return the hash code of the movement layers, buildability and elevation
     */
    @Override
    public int hashCode() {
        return Objects.hash(this.passableLayers, this.buildable, this.elevation);
    }
}
