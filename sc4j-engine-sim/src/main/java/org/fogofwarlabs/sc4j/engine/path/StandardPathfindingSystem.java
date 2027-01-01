package org.fogofwarlabs.sc4j.engine.path;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.column.BooleanColumn;
import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.content.definition.MovementLayerProperties;
import org.fogofwarlabs.sc4j.engine.content.type.MovementLayer;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.event.EventChannel;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.system.ColumnRegistrar;
import org.fogofwarlabs.sc4j.engine.game.tick.GameClock;
import org.fogofwarlabs.sc4j.engine.map.grid.GridTopology;
import org.fogofwarlabs.sc4j.engine.math.IntegerMathUtils;
import org.fogofwarlabs.sc4j.engine.math.MutablePoint;
import org.fogofwarlabs.sc4j.engine.movement.UnitLayerRules;
import org.fogofwarlabs.sc4j.engine.spatial.UnitBounds;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.engine.terrain.GameTerrain;
import org.fogofwarlabs.sc4j.engine.terrain.TerrainChangeListener;
import org.fogofwarlabs.sc4j.engine.terrain.TerrainLayerKey;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;

/**
 * Finds paths for units over the walk cells of the map's terrain. Implements {@link PathfindingSystem}.
 * {@snippet :
 * builder.useSystem(PathfindingSystem.KEY, context -> new StandardPathfindingSystem());
 *}
 * <p>
 * Works on any walk {@link GridTopology}. Every movement layer with pathing ({@link UnitLayerRules#hasPathing}) has its own clearance, and a unit
 * paths over the clearance of its type's layer. A cell is blocked by terrain the layer does not pass ({@link GameTerrain#isPassable}) and by the
 * bounds of placed obstacles ({@link UnitLayerRules#isObstacle}). Terrain changes are read as they are heard ({@link TerrainChangeListener});
 * obstacles are read at the first path query of each tick and of each pause between two ticks; a unit in the game off the map
 * ({@link Unit#isInWorld()}) is no obstacle. A unit on a layer without pathing has no path, reaches every point, has room everywhere and walks
 * straight anywhere.
 * <p>
 * A path is an A* search from the unit's cell to the destination's cell, where a cell narrower than the unit costs more, string pulled into
 * at most {@value #WAYPOINT_CAPACITY} waypoints. A unit on a blocked cell starts from the nearest free cell. A destination on a structure stays
 * the last waypoint, after the free cell nearest to it. A destination on unwalkable terrain ends the path at the nearest free cell, and the path
 * ends when the unit arrives there. A destination whose nearest free cell lies in another component is not reachable. A path update that leaves
 * the unit without a path publishes {@link PathFailedEvent}.
 * <p>
 * Within one tick, a unit whose search matches the last one (same destination, layer, component and size) reuses that path: straight to its
 * first waypoint if the unit can walk there, else after a search to that waypoint. A change of the terrain or the obstacles ends the reuse.
 * <p>
 * A unit keeps its path while the destination stays and it can walk straight to its current waypoint. It moves on to the next waypoint within
 * half a cell of the current one, or within {@value #LOOKAHEAD_CELLS} cells of it if it can walk straight to the next one. A destination that
 * moved by at most {@value #LOOKAHEAD_CELLS} cells to a free cell becomes the last waypoint if the last leg reaches it straight. A unit at the
 * last stored waypoint of a longer path searches again. A unit whose way to its current waypoint is cut searches its way back to that waypoint
 * and keeps the rest of its path; if the waypoint is blocked or in another component, it searches the whole path again.
 * <p>
 * A path update depends only on the terrain, the structures, the unit's position and size, the destination and the searches before it in the
 * same tick; nothing draws a random value, and nothing allocates after attach except when the unit pool's capacity changes. The paths are unit
 * columns, part of the unit pool's hash and snapshot; the clearance is derived and read again after a snapshot is read.
 */
public class StandardPathfindingSystem implements PathfindingSystem, SnapshotContributor, TerrainChangeListener {
    /**
     * The number of waypoints a unit's path holds at most.
     */
    public static final int WAYPOINT_CAPACITY = 24;

    /**
     * The unit column of whether a unit has a path.
     */
    private static final @NotNull ColumnKey<BooleanColumn> HAS_PATH = ColumnKey.ofBoolean("path.has-path", false, ColumnReset.ON_ALLOCATE);
    private static final @NotNull ColumnKey<IntColumn> PATH_FLAGS = ColumnKey.ofInt("path.flags", 0, ColumnReset.ON_ALLOCATE);
    private static final @NotNull ColumnKey<IntColumn> PATH_DESTINATION_X = ColumnKey.ofInt("path.destination-x", 0, ColumnReset.ON_ALLOCATE);
    private static final @NotNull ColumnKey<IntColumn> PATH_DESTINATION_Y = ColumnKey.ofInt("path.destination-y", 0, ColumnReset.ON_ALLOCATE);
    private static final @NotNull ColumnKey<IntColumn> WAYPOINT_COUNT = ColumnKey.ofInt("path.waypoint-count", 0, ColumnReset.ON_ALLOCATE);
    private static final @NotNull ColumnKey<IntColumn> WAYPOINT_INDEX = ColumnKey.ofInt("path.waypoint-index", 0, ColumnReset.ON_ALLOCATE);
    /**
     * The unit column of the horizontal positions of the waypoints of a unit's path, {@link #WAYPOINT_CAPACITY} values per unit.
     */
    private static final @NotNull ColumnKey<IntColumn> WAYPOINTS_X = ColumnKey.ofInts("path.waypoints-x", WAYPOINT_CAPACITY, 0, ColumnReset.ON_ALLOCATE);
    /**
     * The unit column of the vertical positions of the waypoints of a unit's path, {@link #WAYPOINT_CAPACITY} values per unit.
     */
    private static final @NotNull ColumnKey<IntColumn> WAYPOINTS_Y = ColumnKey.ofInts("path.waypoints-y", WAYPOINT_CAPACITY, 0, ColumnReset.ON_ALLOCATE);

    /**
     * The number of cells the search for the free cell nearest to a point visits at most.
     */
    private static final int NEAREST_FREE_LIMIT = 4096;
    /**
     * The divisor of the cell size that gives the distance within which a waypoint is reached.
     */
    private static final int ARRIVAL_DIVISOR = 2;
    /**
     * The number of cells within which a unit moves on to the next waypoint when it can walk straight to it.
     */
    private static final int LOOKAHEAD_CELLS = 3;
    /**
     * The tick boundary count of no structure update and no shared path yet ({@link GameClock#getBoundaryCount()}).
     */
    private static final long NO_BOUNDARY = -1L;
    /**
     * The path flag of a last waypoint on a structure, which a straight walk need not reach.
     */
    private static final int OPEN_END = 1;
    /**
     * The path flag of a path that ends at the free cell nearest to a destination on unwalkable terrain.
     */
    private static final int SHORT_END = 2;
    /**
     * The path flag of a path with more waypoints than stored, searched again at the last stored one.
     */
    private static final int TRUNCATED = 4;

    private static <T> @NotNull T requireAttached(@Nullable T value) {
        if (value == null) {
            throw Exceptions.newIllegalStateException("The standard path finding system is not attached.");
        }

        return value;
    }

    private @Nullable UnitBounds bounds;
    private @Nullable GameTerrain terrain;
    private @Nullable EntityPool<Unit> units;
    private @Nullable UnitLayerRules layerRules;
    private @Nullable GameClock clock;
    private @Nullable EventChannel<PathFailedEvent> failed;

    private @Nullable WalkClearance @NotNull [] clearances;
    private @Nullable GridPathSearch @NotNull [] searches;

    private int arrivalDistance;
    private int lookaheadDistance;

    private int searchCount;

    private long sharedBoundary;
    private int sharedLayer;
    private int sharedGoal;
    private int sharedRequirement;
    private int sharedTargetX;
    private int sharedTargetY;

    private int sharedFlags;
    private int sharedCount;
    private final int @NotNull [] sharedX;
    private final int @NotNull [] sharedY;

    private long structureBoundary;
    private boolean @NotNull [] structurePlaced;
    private int @NotNull [] structureLeft;
    private int @NotNull [] structureTop;
    private int @NotNull [] structureRight;
    private int @NotNull [] structureBottom;

    private final int @NotNull [] pathX;
    private final int @NotNull [] pathY;
    private final int @NotNull [] joinedX;
    private final int @NotNull [] joinedY;

    private @NotNull BooleanColumn hasPath;
    private @NotNull IntColumn pathFlags;
    private @NotNull IntColumn destinationX;
    private @NotNull IntColumn destinationY;
    private @NotNull IntColumn waypointCounts;
    private @NotNull IntColumn waypointIndexes;
    private @NotNull IntColumn waypointX;
    private @NotNull IntColumn waypointY;

    /**
     * Creates a {@link StandardPathfindingSystem} instance; it finds no path until it is attached.
     */
    public StandardPathfindingSystem() {
        this.bounds     = null;
        this.terrain    = null;
        this.units      = null;
        this.layerRules = null;
        this.clock      = null;
        this.failed     = null;

        this.clearances = new WalkClearance[0];
        this.searches   = new GridPathSearch[0];

        this.arrivalDistance   = 0;
        this.lookaheadDistance = 0;

        this.searchCount = 0;

        this.sharedBoundary    = NO_BOUNDARY;
        this.sharedLayer       = TypeRegistry.NO_INDEX;
        this.sharedGoal        = WalkClearance.OUTSIDE;
        this.sharedRequirement = 0;
        this.sharedTargetX     = 0;
        this.sharedTargetY     = 0;

        this.sharedFlags = 0;
        this.sharedCount = 0;
        this.sharedX     = new int[WAYPOINT_CAPACITY];
        this.sharedY     = new int[WAYPOINT_CAPACITY];

        this.structureBoundary = NO_BOUNDARY;
        this.structurePlaced   = new boolean[0];
        this.structureLeft     = new int[0];
        this.structureTop      = new int[0];
        this.structureRight    = new int[0];
        this.structureBottom   = new int[0];

        this.pathX   = new int[WAYPOINT_CAPACITY];
        this.pathY   = new int[WAYPOINT_CAPACITY];
        this.joinedX = new int[WAYPOINT_CAPACITY];
        this.joinedY = new int[WAYPOINT_CAPACITY];

        this.hasPath         = HAS_PATH.createColumn(1);
        this.pathFlags       = PATH_FLAGS.createColumn(1);
        this.destinationX    = PATH_DESTINATION_X.createColumn(1);
        this.destinationY    = PATH_DESTINATION_Y.createColumn(1);
        this.waypointCounts  = WAYPOINT_COUNT.createColumn(1);
        this.waypointIndexes = WAYPOINT_INDEX.createColumn(1);
        this.waypointX       = WAYPOINTS_X.createColumn(1);
        this.waypointY       = WAYPOINTS_Y.createColumn(1);
    }

    /**
     * Declares the columns this system keeps per entity; the game creates them in its pools after the columns of the game definition, in system
     * registration order. Called once per game, after every system is created and before the pools exist.
     * <p>
     * Declares the unit columns of each unit's path.
     *
     * @param registrar receives the columns
     */
    @Override
    public void declareColumns(@NotNull ColumnRegistrar registrar) {
        for (ColumnKey<?> key : List.of(HAS_PATH, PATH_FLAGS, PATH_DESTINATION_X, PATH_DESTINATION_Y, WAYPOINT_COUNT, WAYPOINT_INDEX,
                                        WAYPOINTS_X, WAYPOINTS_Y)) {
            registrar.addColumn(Unit.KIND, key);
        }
    }

    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     * <p>
     * Computes the clearance of the terrain for every movement layer with pathing and creates its search, and binds the channel of
     * {@link PathFailedEvent}.
     * <p>
     * Registers this system as a part of the game's state under the name of its key.
     *
     * @param game the game
     * @throws IllegalStateException if the game has no map
     */
    @Override
    public void attach(@NotNull Game game) {
        GameTerrain gameTerrain = game.getTerrain();
        TypeRegistry<MovementLayer> layers = game.getContent().getDefinition().getTypes(MovementLayer.KIND);
        BooleanColumn pathing = game.getContent().getTable(MovementLayer.KIND).getColumn(MovementLayerProperties.PATHING);
        EntityPool<Unit> pool = game.getPool(Unit.KIND);
        int slotCount = pool.getCapacity() + 1;
        GridTopology walkGrid = gameTerrain.getWalkGrid();
        int cellSize = Math.min(walkGrid.getCellWidth(), walkGrid.getCellHeight());

        this.bounds     = game.getUnitBounds();
        this.terrain    = gameTerrain;
        this.units      = game.getPool(Unit.KIND);
        this.layerRules = new UnitLayerRules(game.getContent());
        this.clock      = game.getClock();
        this.failed     = game.getEvents().getChannel(PathFailedEvent.TYPE);

        this.clearances = new WalkClearance[layers.getCount()];
        this.searches   = new GridPathSearch[layers.getCount()];

        this.arrivalDistance   = Math.max(1, cellSize / ARRIVAL_DIVISOR);
        this.lookaheadDistance = cellSize * LOOKAHEAD_CELLS;

        for (int index = 0; index < layers.getCount(); index++) {
            if (pathing.get(index)) {
                this.clearances[index] = new WalkClearance(gameTerrain, layers.get(index));
                this.searches[index]   = new GridPathSearch(this.clearances[index]);
            }
        }

        this.sharedBoundary = NO_BOUNDARY;

        this.structureBoundary = NO_BOUNDARY;
        this.structurePlaced   = new boolean[slotCount];
        this.structureLeft     = new int[slotCount];
        this.structureTop      = new int[slotCount];
        this.structureRight    = new int[slotCount];
        this.structureBottom   = new int[slotCount];

        this.hasPath         = pool.getColumn(HAS_PATH);
        this.pathFlags       = pool.getColumn(PATH_FLAGS);
        this.destinationX    = pool.getColumn(PATH_DESTINATION_X);
        this.destinationY    = pool.getColumn(PATH_DESTINATION_Y);
        this.waypointCounts  = pool.getColumn(WAYPOINT_COUNT);
        this.waypointIndexes = pool.getColumn(WAYPOINT_INDEX);
        this.waypointX       = pool.getColumn(WAYPOINTS_X);
        this.waypointY       = pool.getColumn(WAYPOINTS_Y);

        pool.addCapacityListener(this::resizeStructures);

        game.addStateContributor(PathfindingSystem.KEY.getName(), this, StateScope.SHARED);
    }

    /**
     * Called when cells of a layer of the terrain changed.
     * <p>
     * Reads the blocked cells of the rectangle again for every movement layer with pathing; the next path query recomputes the clearances. Does
     * nothing before the system is attached.
     *
     * @param key         the key of the changed layer
     * @param firstColumn the first column of the rectangle that holds the changed cells
     * @param firstRow    the first row of the rectangle
     * @param lastColumn  the last column of the rectangle, inclusive
     * @param lastRow     the last row of the rectangle, inclusive
     */
    @Override
    public void onTerrainChanged(@NotNull TerrainLayerKey key, int firstColumn, int firstRow, int lastColumn, int lastRow) {
        GameTerrain attachedTerrain = this.terrain;

        if (attachedTerrain == null) {
            return;
        }

        for (WalkClearance layerClearance : this.clearances) {
            if (layerClearance != null) {
                layerClearance.readTerrain(attachedTerrain, key, firstColumn, firstRow, lastColumn, lastRow);
            }
        }
    }

    /**
     * @return the number of path searches since the system was attached; not part of the simulation state
     */
    public int getSearchCount() {
        return this.searchCount;
    }

    /**
     * Returns how many cells the path searches visited since the system was attached; not part of the simulation state.
     *
     * @return the number of visited cells, over the searches of every movement layer
     * @throws IllegalStateException if the system is not attached
     */
    public long getSearchedCellCount() {
        requireAttached(this.units);

        long count = 0L;

        for (GridPathSearch layerSearch : this.searches) {
            if (layerSearch != null) {
                count += layerSearch.getExpandedCount();
            }
        }

        return count;
    }

    /**
     * Updates the path of a unit to a destination: the unit keeps its current waypoint until it reaches it, then advances to the next one; a
     * unit without a usable path gets a new one. {@link #getWaypoint} reads the current waypoint.
     * <p>
     * An update that leaves the unit without a path publishes {@link PathFailedEvent}.
     *
     * @param unit    the unit
     * @param targetX the x coordinate of the destination
     * @param targetY the y coordinate of the destination
     * @return {@code true} if the unit has a path afterwards, {@code false} if the destination cannot be reached
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public boolean updatePath(@NotNull Unit unit, int targetX, int targetY) {
        if (this.findPath(unit, targetX, targetY)) {
            return true;
        }

        EventChannel<PathFailedEvent> channel = requireAttached(this.failed);

        if (channel.isListened()) {
            PathFailedEvent event = channel.prepare();

            event.set(unit, targetX, targetY);
            channel.publish(event);
        }

        return false;
    }

    /**
     * Checks whether a unit of its size has room to stand at a position, as far as the terrain and the obstacles of its movement layer tell.
     * <p>
     * Tests the clearance of the position's walk cell against the clearance the unit's size needs. A unit on a layer without pathing has room
     * everywhere.
     *
     * @param unit the unit
     * @param x    the x coordinate of the position
     * @param y    the y coordinate of the position
     * @return {@code true} if the unit has room at the position, {@code false} otherwise
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public boolean hasRoom(@NotNull Unit unit, int x, int y) {
        requireAttached(this.units);

        WalkClearance attachedClearance = this.clearances[requireAttached(this.layerRules).getLayerIndex(unit.findType())];

        if (attachedClearance == null) {
            return true;
        }

        this.updateClearances();

        return attachedClearance.getClearance(attachedClearance.findCell(x, y)) >= this.findRequirement(attachedClearance, unit);
    }

    /**
     * Checks whether a unit of its size can walk straight from one position to another, as far as the terrain and the obstacles of its movement
     * layer tell.
     * <p>
     * Samples the walk half a cell apart against the clearance the unit's size needs; in the cells of the two end points a free cell is enough. A
     * unit on a layer without pathing walks straight anywhere.
     *
     * @param unit  the unit
     * @param fromX the x coordinate of the start
     * @param fromY the y coordinate of the start
     * @param toX   the x coordinate of the end
     * @param toY   the y coordinate of the end
     * @return {@code true} if the straight walk is clear for the unit, {@code false} otherwise
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public boolean isClear(@NotNull Unit unit, int fromX, int fromY, int toX, int toY) {
        requireAttached(this.units);

        WalkClearance attachedClearance = this.clearances[requireAttached(this.layerRules).getLayerIndex(unit.findType())];

        if (attachedClearance == null) {
            return true;
        }

        this.updateClearances();

        return attachedClearance.isSegmentClear(fromX, fromY, toX, toY, this.findRequirement(attachedClearance, unit), false);
    }

    /**
     * Checks whether a unit can reach a point over the terrain.
     * <p>
     * Tests whether the free cells nearest to the unit and to the point share a component of the unit's layer. A unit on a layer without
     * pathing reaches every point.
     *
     * @param unit    the unit
     * @param targetX the x coordinate of the point
     * @param targetY the y coordinate of the point
     * @return {@code true} if the point is reachable for the unit, {@code false} otherwise
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public boolean isReachable(@NotNull Unit unit, int targetX, int targetY) {
        requireAttached(this.units);

        WalkClearance attachedClearance = this.clearances[requireAttached(this.layerRules).getLayerIndex(unit.findType())];

        if (attachedClearance == null) {
            return true;
        }

        this.updateClearances();

        int start = attachedClearance.findNearestFree(unit.getPositionX(), unit.getPositionY(), NEAREST_FREE_LIMIT);
        int goal = attachedClearance.findNearestFree(targetX, targetY, NEAREST_FREE_LIMIT);

        return start != WalkClearance.OUTSIDE && attachedClearance.getComponent(start) == attachedClearance.getComponent(goal);
    }

    /**
     * Reads the current waypoint of a unit's path.
     *
     * @param unit     the unit
     * @param waypoint receives the waypoint
     * @return {@code true} if the unit has a path and the waypoint was written, {@code false} otherwise
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public boolean getWaypoint(@NotNull Unit unit, @NotNull MutablePoint waypoint) {
        requireAttached(this.units);

        int slot = unit.getIndex();

        if (!this.hasPath.get(slot)) {
            return false;
        }

        waypoint.set(this.waypointX.get(slot, this.waypointIndexes.get(slot)), this.waypointY.get(slot, this.waypointIndexes.get(slot)));

        return true;
    }

    /**
     * Releases the path of a unit.
     *
     * @param unit the unit
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void releasePath(@NotNull Unit unit) {
        requireAttached(this.units);

        this.hasPath.set(unit.getIndex(), false);
    }

    /**
     * Tests whether this part can write its state concurrently with the other parts of its game that answer {@code true}
     * ({@link StateSnapshotBuffer#capture}). Such a part's {@link #writeSnapshot} only reads, or changes
     * only state that no other part's {@link #writeSnapshot}, {@link StateHashContributor#contributeStateHash} or
     * getter reads, and writes the same values on any thread. It never runs while the game runs a tick or while the same part writes its state for
     * another capture. A part made of other contributors answers for them too ({@link SnapshotContributor#isConcurrentCaptureReady}). A part that
     * answers {@code false} is written alone, after every part before it and before every part after it, as a single writer writes it.
     * <p>
     * Writing reads only this part's own state.
     *
     * @return {@code true}
     */
    @Override
    public boolean canCaptureConcurrently() {
        return true;
    }

    /**
     * Writes this part of the simulation state.
     * <p>
     * Writes nothing; the paths are unit columns.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
    }

    /**
     * Reads this part of the simulation state back, replacing the current values.
     * <p>
     * Reads nothing; forgets the shared path and the structures, which the next path query reads again.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early or its values do not fit this part
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        this.sharedBoundary    = NO_BOUNDARY;
        this.structureBoundary = NO_BOUNDARY;
    }

    /**
     * Keeps, advances, joins or plans the path of a unit to a destination.
     *
     * @return {@code true} if the unit has a path afterwards, {@code false} otherwise
     */
    private boolean findPath(@NotNull Unit unit, int targetX, int targetY) {
        requireAttached(this.units);

        int slot = unit.getIndex();
        int layer = requireAttached(this.layerRules).getLayerIndex(unit.findType());
        WalkClearance attachedClearance = this.clearances[layer];

        if (attachedClearance == null) {
            this.hasPath.set(slot, false);

            return false;
        }

        this.updateClearances();

        if (this.hasPath.get(slot) && (this.destinationX.get(slot) != targetX || this.destinationY.get(slot) != targetY)) {
            this.retarget(attachedClearance, unit, slot, targetX, targetY);
        }

        if (this.hasPath.get(slot) && this.destinationX.get(slot) == targetX && this.destinationY.get(slot) == targetY) {
            int index = this.advance(attachedClearance, slot, unit.getPositionX(), unit.getPositionY());
            int last = this.waypointCounts.get(slot) - 1;
            int flags = this.pathFlags.get(slot);
            boolean arrived = index == last &&
                              IntegerMathUtils.isWithinDistance(unit.getPositionX(), unit.getPositionY(),
                                                                this.waypointX.get(slot, index), this.waypointY.get(slot, index),
                                                                this.arrivalDistance);

            if (arrived && (flags & SHORT_END) != 0) {
                this.hasPath.set(slot, false);

                return false;
            }

            boolean openLeg = index == last && (flags & OPEN_END) != 0;

            if (!(arrived && (flags & TRUNCATED) != 0)) {
                if (openLeg || attachedClearance.isSegmentClear(unit.getPositionX(), unit.getPositionY(),
                                                                this.waypointX.get(slot, index), this.waypointY.get(slot, index), 1, false)) {
                    return true;
                }

                int count = this.waypointCounts.get(slot);

                for (int position = 0; position < count; position++) {
                    this.pathX[position] = this.waypointX.get(slot, position);
                    this.pathY[position] = this.waypointY.get(slot, position);
                }

                if (this.join(attachedClearance, unit, slot, targetX, targetY, flags, this.pathX, this.pathY, index, count)) {
                    return true;
                }
            }
        }

        return this.plan(attachedClearance, unit, slot, layer, targetX, targetY);
    }

    /**
     * Searches a new path for a unit or reuses the shared path of the tick.
     *
     * @return {@code true} if the unit has a path afterwards, {@code false} if the destination cannot be reached
     */
    private boolean plan(@NotNull WalkClearance attachedClearance, @NotNull Unit unit, int slot, int layer, int targetX, int targetY) {
        GridPathSearch attachedSearch = requireAttached(this.searches[layer]);
        int positionX = unit.getPositionX();
        int positionY = unit.getPositionY();
        int start = attachedClearance.findNearestFree(positionX, positionY, NEAREST_FREE_LIMIT);
        int goal = attachedClearance.findNearestFree(targetX, targetY, NEAREST_FREE_LIMIT);

        this.hasPath.set(slot, false);

        if (start == WalkClearance.OUTSIDE || attachedClearance.getComponent(start) != attachedClearance.getComponent(goal)) {
            return false;
        }

        int targetCell = attachedClearance.findCell(targetX, targetY);
        boolean targetFree = targetCell == goal;
        int endX = targetFree ? targetX : attachedClearance.getCenterX(goal);
        int endY = targetFree ? targetY : attachedClearance.getCenterY(goal);
        int requirement = this.findRequirement(attachedClearance, unit);
        long boundary = requireAttached(this.clock).getBoundaryCount();

        if (this.sharedBoundary == boundary && this.sharedLayer == layer && this.sharedGoal == goal && this.sharedRequirement == requirement &&
            this.sharedTargetX == targetX && this.sharedTargetY == targetY) {
            if (attachedClearance.isSegmentClear(positionX, positionY, this.sharedX[0], this.sharedY[0], 1, false)) {
                this.storePath(slot, targetX, targetY, this.sharedFlags, this.sharedCount, this.sharedX, this.sharedY);
                this.advance(attachedClearance, slot, positionX, positionY);

                return true;
            }

            if (this.join(attachedClearance, unit, slot, targetX, targetY, this.sharedFlags, this.sharedX, this.sharedY, 0, this.sharedCount)) {
                return true;
            }
        }

        this.searchCount++;

        if (!attachedSearch.search(positionX, positionY, start, goal, endX, endY, requirement)) {
            return false;
        }

        int count = attachedSearch.getWaypointCount();
        int flags = 0;

        if (!targetFree && (targetCell == WalkClearance.OUTSIDE || attachedClearance.isTerrainBlocked(targetCell))) {
            flags = SHORT_END;
        } else if (!targetFree) {
            // The last leg walks on from the free cell nearest to the structure to the destination on it.
            flags = OPEN_END;
            count++;
        }

        if (count > WAYPOINT_CAPACITY) {
            flags = TRUNCATED;
            count = WAYPOINT_CAPACITY;
        }

        for (int index = 0; index < count; index++) {
            boolean destination = index == attachedSearch.getWaypointCount();

            this.sharedX[index] = destination ? targetX : attachedSearch.getWaypointX(index);
            this.sharedY[index] = destination ? targetY : attachedSearch.getWaypointY(index);
        }

        this.sharedBoundary    = boundary;
        this.sharedLayer       = layer;
        this.sharedGoal        = goal;
        this.sharedRequirement = requirement;
        this.sharedTargetX     = targetX;
        this.sharedTargetY     = targetY;
        this.sharedFlags       = flags;
        this.sharedCount       = count;

        this.storePath(slot, targetX, targetY, flags, count, this.sharedX, this.sharedY);
        this.advance(attachedClearance, slot, positionX, positionY);

        return true;
    }

    /**
     * Gives a unit a path that searches the way to a waypoint of a stored path, then follows that path from the waypoint on. A path longer than
     * the waypoint capacity is cut.
     *
     * @return {@code true} if the unit has the joined path, {@code false} if the waypoint is blocked, in another component or not found
     */
    private boolean join(@NotNull WalkClearance attachedClearance, @NotNull Unit unit, int slot, int targetX, int targetY, int flags,
                         int @NotNull [] pathX, int @NotNull [] pathY, int from, int end) {
        GridPathSearch attachedSearch = requireAttached(this.searches[requireAttached(this.layerRules).getLayerIndex(unit.findType())]);
        int positionX = unit.getPositionX();
        int positionY = unit.getPositionY();
        int joinX = pathX[from];
        int joinY = pathY[from];
        int start = attachedClearance.findNearestFree(positionX, positionY, NEAREST_FREE_LIMIT);
        int joinCell = attachedClearance.findCell(joinX, joinY);

        if (start == WalkClearance.OUTSIDE || attachedClearance.getClearance(joinCell) == 0 ||
            attachedClearance.getComponent(start) != attachedClearance.getComponent(joinCell)) {
            return false;
        }

        this.searchCount++;

        if (!attachedSearch.search(positionX, positionY, start, joinCell, joinX, joinY, this.findRequirement(attachedClearance, unit))) {
            return false;
        }

        // The search's last waypoint is the joined waypoint itself, so the stored path follows on after it.
        int leading = attachedSearch.getWaypointCount();
        int total = leading + end - from - 1;
        int count = Math.min(total, WAYPOINT_CAPACITY);

        for (int index = 0; index < count; index++) {
            this.joinedX[index] = index < leading ? attachedSearch.getWaypointX(index) : pathX[from + 1 + index - leading];
            this.joinedY[index] = index < leading ? attachedSearch.getWaypointY(index) : pathY[from + 1 + index - leading];
        }

        this.storePath(slot, targetX, targetY, total > WAYPOINT_CAPACITY ? TRUNCATED : flags, count, this.joinedX, this.joinedY);
        this.advance(attachedClearance, slot, positionX, positionY);

        return true;
    }

    /**
     * Gives a unit's slot a path from its first waypoint on.
     */
    private void storePath(int slot, int targetX, int targetY, int flags, int count, int @NotNull [] pathX, int @NotNull [] pathY) {
        for (int index = 0; index < count; index++) {
            this.waypointX.set(slot, index, pathX[index]);
            this.waypointY.set(slot, index, pathY[index]);
        }

        this.hasPath.set(slot, true);
        this.pathFlags.set(slot, flags);
        this.destinationX.set(slot, targetX);
        this.destinationY.set(slot, targetY);
        this.waypointCounts.set(slot, count);
        this.waypointIndexes.set(slot, 0);
    }

    /**
     * Moves the end of a path to a new destination near the old one, if the new destination lies on a free cell and the last leg reaches it
     * straight.
     */
    private void retarget(@NotNull WalkClearance attachedClearance, @NotNull Unit unit, int slot, int targetX, int targetY) {
        if (this.pathFlags.get(slot) != 0 ||
            !IntegerMathUtils.isWithinDistance(this.destinationX.get(slot), this.destinationY.get(slot), targetX, targetY, this.lookaheadDistance)) {
            return;
        }

        int last = this.waypointCounts.get(slot) - 1;
        int legX = this.waypointIndexes.get(slot) < last ? this.waypointX.get(slot, last - 1) : unit.getPositionX();
        int legY = this.waypointIndexes.get(slot) < last ? this.waypointY.get(slot, last - 1) : unit.getPositionY();

        if (attachedClearance.getClearance(attachedClearance.findCell(targetX, targetY)) == 0 ||
            !attachedClearance.isSegmentClear(legX, legY, targetX, targetY, 1, false)) {
            return;
        }

        this.waypointX.set(slot, last, targetX);
        this.waypointY.set(slot, last, targetY);
        this.destinationX.set(slot, targetX);
        this.destinationY.set(slot, targetY);
    }

    /**
     * Advances a unit's path past the waypoints it reached: within the arrival distance of the current waypoint, or within the lookahead
     * distance if the unit can walk straight to the next one.
     *
     * @return the current waypoint afterwards
     */
    private int advance(@NotNull WalkClearance attachedClearance, int slot, int positionX, int positionY) {
        int index = this.waypointIndexes.get(slot);
        int last = this.waypointCounts.get(slot) - 1;

        while (index < last) {
            int currentX = this.waypointX.get(slot, index);
            int currentY = this.waypointY.get(slot, index);

            if (!IntegerMathUtils.isWithinDistance(positionX, positionY, currentX, currentY, this.arrivalDistance) &&
                !(IntegerMathUtils.isWithinDistance(positionX, positionY, currentX, currentY, this.lookaheadDistance) &&
                  attachedClearance.isSegmentClear(positionX, positionY,
                                                   this.waypointX.get(slot, index + 1), this.waypointY.get(slot, index + 1), 1, false))) {
                break;
            }

            index++;
        }

        this.waypointIndexes.set(slot, index);

        return index;
    }

    /**
     * Returns the clearance a unit's size needs: {@code 1} for a unit within half a cell of its position, plus one for every further cell its
     * bounds reach, at most the largest clearance.
     */
    private int findRequirement(@NotNull WalkClearance attachedClearance, @NotNull Unit unit) {
        int positionX = unit.getPositionX();
        int positionY = unit.getPositionY();
        UnitBounds attachedBounds = requireAttached(this.bounds);
        int extent = Math.max(Math.max(positionX - attachedBounds.getLeft(unit), attachedBounds.getRight(unit) - positionX),
                              Math.max(positionY - attachedBounds.getTop(unit), attachedBounds.getBottom(unit) - positionY));
        int cellSize = attachedClearance.getCellSize();
        int beyond = extent - cellSize / ARRIVAL_DIVISOR;
        int requirement = beyond > 0 ? 1 + (beyond + cellSize - 1) / cellSize : 1;

        return Math.min(requirement, WalkClearance.MAXIMUM_CLEARANCE);
    }

    /**
     * Brings the clearance of every layer up to date before a query reads it: the structures as of the first query of the tick or pause, the
     * terrain as of now. A change drops the shared path, which was searched on the earlier clearance.
     */
    private void updateClearances() {
        this.updateStructures();

        for (WalkClearance layerClearance : this.clearances) {
            if (layerClearance != null && layerClearance.update()) {
                this.sharedBoundary = NO_BOUNDARY;
            }
        }
    }

    /**
     * Reads the structures of the unit pool into the clearance of every layer, once per tick and once per pause between two ticks.
     */
    private void updateStructures() {
        GameClock attachedClock = requireAttached(this.clock);

        if (this.structureBoundary == attachedClock.getBoundaryCount()) {
            return;
        }

        EntityPool<Unit> pool = requireAttached(this.units);
        UnitBounds attachedBounds = requireAttached(this.bounds);
        int indexBase = pool.getIndexBase();

        this.structureBoundary = attachedClock.getBoundaryCount();

        for (int slot = 1; slot < this.structurePlaced.length; slot++) {
            int index = slot - 1 + indexBase;
            Unit unit = pool.isAllocated(index) ? pool.get(index) : null;
            boolean placed = unit != null && this.isStructure(unit);
            int left = placed ? attachedBounds.getLeft(unit) : 0;
            int top = placed ? attachedBounds.getTop(unit) : 0;
            int right = placed ? attachedBounds.getRight(unit) : 0;
            int bottom = placed ? attachedBounds.getBottom(unit) : 0;

            if (placed == this.structurePlaced[slot] && left == this.structureLeft[slot] && top == this.structureTop[slot] &&
                right == this.structureRight[slot] && bottom == this.structureBottom[slot]) {
                continue;
            }

            for (WalkClearance layerClearance : this.clearances) {
                if (layerClearance != null && this.structurePlaced[slot]) {
                    layerClearance.removeStructure(this.structureLeft[slot], this.structureTop[slot],
                                                   this.structureRight[slot], this.structureBottom[slot]);
                }

                if (layerClearance != null && placed) {
                    layerClearance.addStructure(left, top, right, bottom);
                }
            }

            this.structurePlaced[slot] = placed;
            this.structureLeft[slot]   = left;
            this.structureTop[slot]    = top;
            this.structureRight[slot]  = right;
            this.structureBottom[slot] = bottom;
        }
    }

    /**
     * Resizes the structure slots to the unit pool's capacity and removes the structures of dropped slots from the clearances.
     */
    private void resizeStructures(@NotNull EntityPool<?> pool, int previousCapacity) {
        int slotCount = pool.getCapacity() + 1;

        for (int slot = slotCount; slot < this.structurePlaced.length; slot++) {
            for (WalkClearance layerClearance : this.clearances) {
                if (layerClearance != null && this.structurePlaced[slot]) {
                    layerClearance.removeStructure(this.structureLeft[slot], this.structureTop[slot],
                                                   this.structureRight[slot], this.structureBottom[slot]);
                }
            }
        }

        this.structureBoundary = NO_BOUNDARY;
        this.structurePlaced   = Arrays.copyOf(this.structurePlaced, slotCount);
        this.structureLeft     = Arrays.copyOf(this.structureLeft, slotCount);
        this.structureTop      = Arrays.copyOf(this.structureTop, slotCount);
        this.structureRight    = Arrays.copyOf(this.structureRight, slotCount);
        this.structureBottom   = Arrays.copyOf(this.structureBottom, slotCount);
    }

    private boolean isStructure(@NotNull Unit unit) {
        UnitType type = unit.findType();

        boolean offMap = unit.isInGame() && !unit.isInWorld();

        return type != null && !offMap && requireAttached(this.bounds).isPlaced(unit) && requireAttached(this.layerRules).isObstacle(type);
    }
}
