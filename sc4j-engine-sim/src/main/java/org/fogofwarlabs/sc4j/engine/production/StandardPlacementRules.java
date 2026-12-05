package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.property.CollisionShapeProperty;
import org.fogofwarlabs.sc4j.engine.content.property.FootprintProperty;
import org.fogofwarlabs.sc4j.engine.content.table.TypeTable;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.map.grid.CellRange;
import org.fogofwarlabs.sc4j.engine.map.grid.GridTopology;
import org.fogofwarlabs.sc4j.engine.movement.MotionState;
import org.fogofwarlabs.sc4j.engine.movement.MovementSystem;
import org.fogofwarlabs.sc4j.engine.movement.UnitLayerRules;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.spatial.SpatialIndex;
import org.fogofwarlabs.sc4j.engine.spatial.UnitFilter;
import org.fogofwarlabs.sc4j.engine.spatial.UnitList;
import org.fogofwarlabs.sc4j.engine.terrain.GameTerrain;
import org.fogofwarlabs.sc4j.engine.visibility.VisibilitySystem;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Places buildings on the buildable tiles of the game's terrain, away from units that cannot be pushed aside: the engine default
 * {@link PlacementRules}, which the {@link StandardConstructionSystem} creates for its game.
 * <p>
 * A building's footprint is the block of cells of its type's footprint ({@link UnitProperties#FOOTPRINT}) on the tile grid of the game's terrain
 * ({@link Game#findTerrain()}), centered on the site; without a map, or for a type without footprint, it is the type's collision bounds
 * ({@link UnitProperties#COLLISION}). A site takes the building when the footprint lies on the map, every tile that overlaps the footprint
 * ({@link GridTopology#overlaps}) is buildable on the terrain (any site without a map) and no placement blocker overlaps the footprint by its bounds
 * in the spatial index. A placement blocker is an obstacle ({@link UnitLayerRules#isObstacle}) or a unit the movement state marks immovable
 * ({@link MotionState#isImmovable}); a check for a viewer counts the blockers the game's {@link VisibilitySystem} shows the viewer, and the
 * builder of a check blocks only when it is an obstacle, which stays where it stands, such as a building: a worker goes to the site or becomes
 * the building. The site grid is the terrain's tile grid; a cell's check reads the cell's buildability and the blockers over the cell's bounds
 * within the footprint. A site has no attached footprint.
 * <p>
 * Determinism contract: the checks read the game state, draw no random value and allocate nothing.
 */
public final class StandardPlacementRules implements PlacementRules {
    /**
     * The divisor that gives the half of a footprint.
     */
    private static final int HALF = 2;

    private final @Nullable GameTerrain terrain;

    private final @NotNull TypeTable<UnitType> unitTypes;
    private final @NotNull UnitLayerRules layerRules;

    private final @NotNull MotionState motion;
    private final @NotNull SpatialIndex spatialIndex;
    private final @NotNull VisibilitySystem visibility;

    private final @NotNull UnitFilter blockerFilter;
    private final @NotNull UnitList blockers;
    private final @NotNull CellRange tiles;

    private @Nullable Player viewer;
    private @Nullable Unit builder;

    /**
     * Creates a {@link StandardPlacementRules} instance for a game whose systems exist; it reads the game's terrain, the unit types, the movement
     * state, the spatial index and the visibility of the game.
     *
     * @param game the game
     * @throws IllegalStateException if the game has no movement system or no spatial index
     */
    public StandardPlacementRules(@NotNull Game game) {
        this.terrain = game.findTerrain();

        this.unitTypes  = game.getContent().getTable(UnitType.KIND);
        this.layerRules = new UnitLayerRules(game.getContent());

        this.motion       = game.getSystem(MovementSystem.KEY).requireMotionState();
        this.spatialIndex = game.getSystem(SpatialIndex.KEY);
        this.visibility   = game.getSystem(VisibilitySystem.KEY);

        this.blockerFilter = this::isViewedBlocker;
        this.blockers      = new UnitList(1);
        this.tiles         = new CellRange();

        this.viewer  = null;
        this.builder = null;
    }

    /**
     * Returns the terrain of the game whose buildable tiles buildings are placed on; without a map buildings are placed anywhere free of blockers.
     *
     * @return the terrain, or {@code null} if the game has no map
     */
    public @Nullable GameTerrain getTerrain() {
        return this.terrain;
    }

    /**
     * Returns the width of a building's footprint.
     * <p>
     * The width is the footprint's columns times the cell width of the terrain's tile grid, or the width of the type's collision bounds without a
     * map or a footprint.
     *
     * @param type the building type
     * @return the width in world units
     */
    @Override
    public int getFootprintWidth(@NotNull UnitType type) {
        return this.getFootprintExtent(type, FootprintProperty.WIDTH_OFFSET);
    }

    /**
     * Returns the height of a building's footprint.
     * <p>
     * The height is the footprint's rows times the cell height of the terrain's tile grid, or the height of the type's collision bounds without a
     * map or a footprint.
     *
     * @param type the building type
     * @return the height in world units
     */
    @Override
    public int getFootprintHeight(@NotNull UnitType type) {
        return this.getFootprintExtent(type, FootprintProperty.HEIGHT_OFFSET);
    }

    /**
     * Returns the distance between two neighbouring sites of a building type that a search for a site tries, for example the computer players'
     * search around their base.
     * <p>
     * The step is the cell width of the terrain's tile grid, or the footprint width without a map.
     *
     * @param type the building type
     * @return the distance in world units, at least {@code 1}
     */
    @Override
    public int getSiteStep(@NotNull UnitType type) {
        GameTerrain attachedTerrain = this.terrain;

        return Math.max(1, attachedTerrain != null ? attachedTerrain.getTileGrid().getCellWidth() : this.getFootprintWidth(type));
    }

    /**
     * Checks whether a unit keeps a building from being placed over it.
     * <p>
     * An obstacle or an immovable unit blocks, since it cannot be pushed aside; a unit without type does not.
     *
     * @param unit the unit
     * @return {@code true} if the unit blocks a building's placement, {@code false} otherwise
     */
    @Override
    public boolean isPlacementBlocker(@NotNull Unit unit) {
        UnitType type = unit.getType();

        return type != null && (this.layerRules.isObstacle(type) || this.motion.isImmovable(unit));
    }

    /**
     * Returns the grid whose cells a building's footprint covers and on which sites line up, for example the tile grid of the terrain of the
     * game's map; a client snaps its placement footprint to the grid and shows the verdict of each covered cell ({@link #checkCell}).
     *
     * @return the tile grid of the terrain, or {@code null} without a map
     */
    @Override
    public @Nullable GridTopology findSiteGrid() {
        GameTerrain attachedTerrain = this.terrain;

        return attachedTerrain != null ? attachedTerrain.getTileGrid() : null;
    }


    /**
     * Checks whether a site takes a building that a builder places, as a viewer knows it: the terrain under its footprint and the units on it
     * that the viewer sees, the builder only when it stays where it stands.
     * <p>
     * The terrain is checked first: a site whose footprint leaves the map or overlaps a tile that is not buildable is
     * {@link PlacementVerdict#NOT_BUILDABLE}, a site a placement blocker overlaps {@link PlacementVerdict#BLOCKED}; the builder counts only when it
     * is an obstacle.
     *
     * @param builder the unit that places the building, or {@code null} for a site without builder
     * @param type    the building type
     * @param x       the x coordinate of the site's center
     * @param y       the y coordinate of the site's center
     * @param viewer  the player whose view counts, or {@code null} for every unit
     * @return the verdict of the site
     */
    @Override
    public @NotNull PlacementVerdict checkSite(@Nullable Unit builder, @NotNull UnitType type, int x, int y, @Nullable Player viewer) {
        int left = x - this.getFootprintWidth(type) / HALF;
        int top = y - this.getFootprintHeight(type) / HALF;
        int right = left + this.getFootprintWidth(type) - 1;
        int bottom = top + this.getFootprintHeight(type) - 1;

        GameTerrain attachedTerrain = this.terrain;

        if (attachedTerrain != null && !this.isBuildable(attachedTerrain, left, top, right, bottom)) {
            return PlacementVerdict.NOT_BUILDABLE;
        }

        return this.findBlockers(builder, left, top, right, bottom, viewer);
    }

    /**
     * Checks one cell of the site grid under the footprint of a building that a builder places, as a viewer knows it: the cell's terrain and the
     * units the viewer sees on the part of the footprint the cell covers, the builder only when it stays where it stands. The site takes the
     * building when it takes the footprint and every covered cell is placeable.
     * <p>
     * A cell off the map or not buildable is {@link PlacementVerdict#NOT_BUILDABLE}; a cell whose bounds within the footprint a placement
     * blocker overlaps is {@link PlacementVerdict#BLOCKED}, the builder only when it is an obstacle. Without a map the verdict is the site's.
     *
     * @param builder the unit that places the building, or {@code null} for a site without builder
     * @param type    the building type
     * @param x       the x coordinate of the site's center
     * @param y       the y coordinate of the site's center
     * @param column  the column of the cell on the site grid ({@link #findSiteGrid})
     * @param row     the row of the cell on the site grid
     * @param viewer  the player whose view counts, or {@code null} for every unit
     * @return the verdict of the cell
     */
    @Override
    public @NotNull PlacementVerdict checkCell(@Nullable Unit builder, @NotNull UnitType type, int x, int y, int column, int row,
                                               @Nullable Player viewer) {
        GameTerrain attachedTerrain = this.terrain;

        if (attachedTerrain == null) {
            return this.checkSite(builder, type, x, y, viewer);
        }

        GridTopology grid = attachedTerrain.getTileGrid();

        if (!grid.contains(column, row) || !attachedTerrain.isBuildable(column, row)) {
            return PlacementVerdict.NOT_BUILDABLE;
        }

        int footprintLeft = x - this.getFootprintWidth(type) / HALF;
        int footprintTop = y - this.getFootprintHeight(type) / HALF;

        int cellLeft = Integer.MAX_VALUE;
        int cellTop = Integer.MAX_VALUE;
        int cellRight = Integer.MIN_VALUE;
        int cellBottom = Integer.MIN_VALUE;

        for (int corner = 0; corner < grid.getCornerCount(); corner++) {
            int cornerX = grid.getCornerX(column, row, corner);
            int cornerY = grid.getCornerY(column, row, corner);

            cellLeft   = Math.min(cellLeft, cornerX);
            cellTop    = Math.min(cellTop, cornerY);
            cellRight  = Math.max(cellRight, cornerX - 1);
            cellBottom = Math.max(cellBottom, cornerY - 1);
        }

        int left = Math.max(cellLeft, footprintLeft);
        int top = Math.max(cellTop, footprintTop);
        int right = Math.min(cellRight, footprintLeft + this.getFootprintWidth(type) - 1);
        int bottom = Math.min(cellBottom, footprintTop + this.getFootprintHeight(type) - 1);

        if (left > right || top > bottom) {
            return PlacementVerdict.PLACEABLE;
        }

        return this.findBlockers(builder, left, top, right, bottom, viewer);
    }

    private @NotNull PlacementVerdict findBlockers(@Nullable Unit checkedBuilder, int left, int top, int right, int bottom, @Nullable Player viewer) {
        this.viewer  = viewer;
        this.builder = checkedBuilder;

        this.spatialIndex.findInRectangle(left, top, right, bottom, this.blockerFilter, this.blockers);

        this.viewer  = null;
        this.builder = null;

        return this.blockers.isEmpty() ? PlacementVerdict.PLACEABLE : PlacementVerdict.BLOCKED;
    }

    /**
     * Checks whether a unit the spatial index finds blocks the checked site: a placement blocker the viewer sees, the builder only when it is an
     * obstacle, which stays where it stands.
     */
    private boolean isViewedBlocker(@NotNull Unit unit) {
        Player currentViewer = this.viewer;

        return (unit != this.builder || this.layerRules.isObstacle(unit.getType())) && this.isPlacementBlocker(unit) &&
               (currentViewer == null || this.visibility.isUnitVisible(currentViewer, unit));
    }

    private boolean isBuildable(@NotNull GameTerrain terrain, int left, int top, int right, int bottom) {
        GridTopology grid = terrain.getTileGrid();

        if (!grid.contains(grid.findColumn(left, top), grid.findRow(left, top)) ||
            !grid.contains(grid.findColumn(right, bottom), grid.findRow(right, bottom))) {
            return false;
        }

        CellRange range = this.tiles;

        range.set(grid, left, top, right, bottom);

        for (int row = range.getFirstRow(); row <= range.getLastRow(); row++) {
            for (int column = range.getFirstColumn(); column <= range.getLastColumn(); column++) {
                if (grid.overlaps(column, row, left, top, right, bottom) && !terrain.isBuildable(column, row)) {
                    return false;
                }
            }
        }

        return true;
    }

    private int getFootprintExtent(@NotNull UnitType type, int offset) {
        int typeIndex = this.unitTypes.indexOf(type);
        int cells = this.unitTypes.getColumn(UnitProperties.FOOTPRINT).get(typeIndex * FootprintProperty.VALUE_COUNT + offset);
        GameTerrain attachedTerrain = this.terrain;
        boolean horizontal = offset == FootprintProperty.WIDTH_OFFSET;

        if (cells > 0 && attachedTerrain != null) {
            GridTopology grid = attachedTerrain.getTileGrid();

            return cells * (horizontal ? grid.getCellWidth() : grid.getCellHeight());
        }

        IntColumn shapes = this.unitTypes.getColumn(UnitProperties.COLLISION);
        int shape = typeIndex * CollisionShapeProperty.VALUE_COUNT;

        return horizontal
               ? shapes.get(shape + CollisionShapeProperty.LEFT_OFFSET) + shapes.get(shape + CollisionShapeProperty.RIGHT_OFFSET) + 1
               : shapes.get(shape + CollisionShapeProperty.UP_OFFSET) + shapes.get(shape + CollisionShapeProperty.DOWN_OFFSET) + 1;
    }
}
