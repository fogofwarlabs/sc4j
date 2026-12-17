package org.fogofwarlabs.sc4j.engine.visibility;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.column.BooleanColumn;
import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.table.GameContent;
import org.fogofwarlabs.sc4j.engine.content.type.Stat;
import org.fogofwarlabs.sc4j.engine.content.type.UnitTag;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.entity.pool.PoolCapacityListener;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.PlayerRelations;
import org.fogofwarlabs.sc4j.engine.game.system.ColumnRegistrar;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.fogofwarlabs.sc4j.engine.map.MapModel;
import org.fogofwarlabs.sc4j.engine.map.grid.GridTopology;
import org.fogofwarlabs.sc4j.engine.math.IntegerMathUtils;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.player.PlayerSet;
import org.fogofwarlabs.sc4j.engine.rules.modifier.StatQuery;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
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

/**
 * Implements {@link VisibilitySystem} over the cells of the map's topology ({@link MapModel#getTopology()}), square or isometric, for any number
 * of players. A mod registers it under {@link VisibilitySystem#KEY} and lists it as a tick phase.
 * {@snippet :
 * builder.useSystem(VisibilitySystem.KEY, context -> new StandardVisibilitySystem())
 *        .addTickPhase(VisibilitySystem.KEY);
 *}
 * <p>
 * A unit sees the sight range of its type, in world units, after the owner's {@link Stat#SIGHT_RANGE} modifiers. Each tick the phase hides every
 * cell, then reveals the sight of every owned unit, in pool order, to the vision recipients of its owner
 * ({@link PlayerRelations#getVisionRecipients}). A sight spreads from the unit's cell ring by ring ({@link GridTopology#getRingColumn}): a cell is
 * revealed if its center lies within the sight range, it lies no higher than the walk cell the unit stands on, and a neighbour of it on an
 * inner ring was revealed by the same sight. The elevation of a cell is the highest elevation of the walk cells whose centers lie in it; terrain
 * changes update it ({@link TerrainChangeListener}).
 * <p>
 * A cloaked unit is detected by its owner and the players its owner shares its vision with. After each phase it is also detected by the vision
 * recipients of the owner of every complete detector (a unit whose type has the tag {@link UnitTag#DETECTOR}) whose sight range reaches the
 * unit's position by Euclidean distance. The relations are read when used.
 * <p>
 * Determinism contract: the phase visits the units in pool order and the cells of a sight in the topology's ring order; the queries read the
 * state of the last update. Nothing draws a random value or allocates. The visible, explored and detection bits, one bit per player in the
 * words of a {@link PlayerSet}, are part of the state hash and the snapshot; the detection words follow the capacity of the unit pool
 * ({@link PoolCapacityListener}). The cloaked flags are a unit column.
 */
public final class StandardVisibilitySystem implements VisibilitySystem, StateHashContributor, SnapshotContributor, TickPhase, TerrainChangeListener {
    /**
     * The unit column of whether a unit is cloaked.
     */
    private static final @NotNull ColumnKey<BooleanColumn> CLOAKED = ColumnKey.ofBoolean("visibility.cloaked", false, ColumnReset.ON_ALLOCATE);
    /**
     * The walk cell that ends the walk cells of a cell.
     */
    private static final int NO_WALK_CELL = -1;

    private static <T> @NotNull T requireAttached(@Nullable T value) {
        if (value == null) {
            throw Exceptions.newIllegalStateException("The standard visibility system is not attached.");
        }

        return value;
    }

    private @Nullable EntityPool<Unit> units;
    private @Nullable GameContent content;
    private @Nullable StatQuery<UnitType> statQuery;
    private @NotNull BooleanColumn cloaked;
    private @Nullable PlayerRelations relations;

    private @Nullable GridTopology cells;
    private @Nullable GameTerrain terrain;

    private int wordCount;
    private long @NotNull [] visible;
    private long @NotNull [] explored;
    private long @NotNull [] detections;

    private int @NotNull [] cellElevations;
    private int @NotNull [] firstWalkCells;
    private int @NotNull [] nextWalkCells;

    private int @NotNull [] elevationMarks;
    private int elevationMark;

    private int @NotNull [] reachMarks;
    private int @NotNull [] reachRings;
    private int reachMark;

    /**
     * Creates a {@link StandardVisibilitySystem} instance that sees nothing until it is attached.
     */
    public StandardVisibilitySystem() {
        this.units     = null;
        this.content   = null;
        this.statQuery = null;
        this.cloaked   = CLOAKED.createColumn(1);
        this.relations = null;

        this.cells   = null;
        this.terrain = null;

        this.wordCount  = 0;
        this.visible    = new long[0];
        this.explored   = new long[0];
        this.detections = new long[0];

        this.cellElevations = new int[0];
        this.firstWalkCells = new int[0];
        this.nextWalkCells  = new int[0];

        this.elevationMarks = new int[0];
        this.elevationMark  = 0;

        this.reachMarks = new int[0];
        this.reachRings = new int[0];
        this.reachMark  = 0;
    }

    /**
     * Declares the columns this system keeps per entity; the game creates them in its pools after the columns of the game definition, in system
     * registration order. Called once per game, after every system is created and before the pools exist.
     * <p>
     * Declares the unit column of the cloaked flag.
     *
     * @param registrar receives the columns
     */
    @Override
    public void declareColumns(@NotNull ColumnRegistrar registrar) {
        registrar.addColumn(Unit.KIND, CLOAKED);
    }

    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     * <p>
     * Binds the unit pool, the content, the player relations and the map, creates the words for the player count, reads the elevation of every
     * cell and follows the capacity of the unit pool.
     *
     * @param game the game
     * @throws IllegalStateException if the game has no map
     */
    @Override
    public void attach(@NotNull Game game) {
        GridTopology topology = game.getMap().getTopology();
        GameTerrain gameTerrain = game.getTerrain();
        GridTopology walkCells = gameTerrain.getWalkGrid();
        int cellCount = topology.getColumnCount() * topology.getRowCount();

        this.units     = game.getPool(Unit.KIND);
        this.content   = game.getContent();
        this.statQuery = new StatQuery<>(game);
        this.cloaked   = this.units.getColumn(CLOAKED);
        this.relations = game.getRelations();

        this.cells   = topology;
        this.terrain = gameTerrain;

        this.wordCount  = PlayerSet.getWordCount(game.getPlayerCount());
        this.visible    = new long[cellCount * this.wordCount];
        this.explored   = new long[cellCount * this.wordCount];
        this.detections = new long[Math.multiplyExact(this.units.getCapacity() + 1, this.wordCount)];

        this.cellElevations = new int[cellCount];
        this.firstWalkCells = new int[cellCount];
        this.nextWalkCells  = new int[walkCells.getColumnCount() * walkCells.getRowCount()];

        this.elevationMarks = new int[cellCount];
        this.elevationMark  = 0;

        this.reachMarks = new int[cellCount];
        this.reachRings = new int[cellCount];
        this.reachMark  = 0;

        this.linkWalkCells(walkCells, topology);

        for (int cell = 0; cell < cellCount; cell++) {
            this.cellElevations[cell] = this.findCellElevation(gameTerrain, cell);
        }

        this.units.addCapacityListener(this::resizeDetections);
    }

    /**
     * Called when cells of a layer of the terrain changed.
     * <p>
     * Recomputes the elevation of every cell that holds the center of a walk cell of the rectangle if the elevations changed. Does nothing before
     * the system is attached.
     *
     * @param key         the key of the changed layer
     * @param firstColumn the first column of the rectangle that holds the changed cells
     * @param firstRow    the first row of the rectangle
     * @param lastColumn  the last column of the rectangle, inclusive
     * @param lastRow     the last row of the rectangle, inclusive
     */
    @Override
    public void onTerrainChanged(@NotNull TerrainLayerKey key, int firstColumn, int firstRow, int lastColumn, int lastRow) {
        GridTopology topology = this.cells;
        GameTerrain attachedTerrain = this.terrain;

        if (key != TerrainLayerKey.ELEVATION || topology == null || attachedTerrain == null) {
            return;
        }

        GridTopology walkCells = attachedTerrain.getWalkGrid();
        int columnEnd = Math.min(lastColumn, walkCells.getColumnCount() - 1);
        int rowEnd = Math.min(lastRow, walkCells.getRowCount() - 1);
        int mark = this.nextElevationMark();

        for (int walkRow = Math.max(firstRow, 0); walkRow <= rowEnd; walkRow++) {
            for (int walkColumn = Math.max(firstColumn, 0); walkColumn <= columnEnd; walkColumn++) {
                int cell = this.findCell(walkCells.getCenterX(walkColumn, walkRow), walkCells.getCenterY(walkColumn, walkRow));

                if (cell >= 0 && this.elevationMarks[cell] != mark) {
                    this.elevationMarks[cell] = mark;
                    this.cellElevations[cell] = this.findCellElevation(attachedTerrain, cell);
                }
            }
        }
    }

    /**
     * Checks whether a player currently sees a point.
     *
     * @param player the player
     * @param x      the x coordinate
     * @param y      the y coordinate
     * @return {@code true} if the point is in the player's sight, {@code false} otherwise
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public boolean isVisible(@NotNull Player player, int x, int y) {
        int cell = this.findCell(x, y);

        return cell >= 0 && this.hasBit(this.visible, cell, player);
    }

    /**
     * Checks whether a player has ever seen a point.
     *
     * @param player the player
     * @param x      the x coordinate
     * @param y      the y coordinate
     * @return {@code true} if the point is explored by the player, {@code false} otherwise
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public boolean isExplored(@NotNull Player player, int x, int y) {
        int cell = this.findCell(x, y);

        return cell >= 0 && this.hasBit(this.explored, cell, player);
    }

    /**
     * Checks whether a player sees a unit: the unit is in the player's sight and, if it is cloaked, detected by the player.
     *
     * @param player the player
     * @param unit   the unit
     * @return {@code true} if the player sees the unit, {@code false} otherwise
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public boolean isUnitVisible(@NotNull Player player, @NotNull Unit unit) {
        return this.isVisible(player, unit.getPositionX(), unit.getPositionY()) && this.isDetected(player, unit);
    }

    /**
     * Checks whether a player detects a unit that may be hidden from it, such as a cloaked unit.
     * <p>
     * Detects a cloaked unit for its owner, the players its owner shares its vision with and the players the detectors of the last phase reached.
     *
     * @param player the player
     * @param unit   the unit
     * @return {@code true} if the unit is not hidden from the player, {@code false} otherwise
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public boolean isDetected(@NotNull Player player, @NotNull Unit unit) {
        requireAttached(this.units);

        int index = unit.getIndex();
        Player owner = unit.getOwner();

        if (!this.cloaked.get(index) || owner == player || this.hasBit(this.detections, index, player)) {
            return true;
        }

        return owner != null && requireAttached(this.relations).sharesVision(owner, player);
    }

    /**
     * Returns the current sight range of a unit, after its stat modifiers.
     * <p>
     * Reads the unit type's sight range after the owner's {@link Stat#SIGHT_RANGE} modifiers; a unit without a type sees nothing.
     *
     * @param unit the unit
     * @return the sight range in world units
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public int getSightRange(@NotNull Unit unit) {
        GameContent attachedContent = requireAttached(this.content);
        UnitType type = unit.getType();

        if (type == null) {
            return 0;
        }

        int sightRange = attachedContent.getTable(UnitType.KIND).get(UnitProperties.SIGHT_RANGE, type);
        Player owner = unit.getOwner();

        if (owner == null) {
            return sightRange;
        }

        return attachedContent.getDefinition().getRules().apply(Stat.SIGHT_RANGE, requireAttached(this.statQuery).set(owner, type, type, unit),
                                                                sightRange);
    }

    /**
     * Updates the sight a unit gives its owner after it moved, changed type or changed its sight range.
     * <p>
     * Reveals the unit's sight to the vision recipients of its owner. A unit without an owner or sight, or outside the map, reveals nothing.
     *
     * @param unit the unit
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void updateSight(@NotNull Unit unit) {
        GridTopology topology = requireAttached(this.cells);
        GameTerrain attachedTerrain = requireAttached(this.terrain);
        Player owner = unit.getOwner();
        int sightRange = this.getSightRange(unit);
        int x = unit.getPositionX();
        int y = unit.getPositionY();
        int column = topology.findColumn(x, y);
        int row = topology.findRow(x, y);

        if (owner == null || sightRange <= 0 || !topology.contains(column, row)) {
            return;
        }

        PlayerSet recipients = requireAttached(this.relations).getVisionRecipients(owner);
        GridTopology walkCells = attachedTerrain.getWalkGrid();
        int elevation = attachedTerrain.getElevation(walkCells.findColumn(x, y), walkCells.findRow(x, y));
        long rangeSquared = (long) sightRange * sightRange;
        int offset = Math.abs(x - topology.getCenterX(column, row)) + Math.abs(y - topology.getCenterY(column, row));
        int ringCount = topology.getRingCount(sightRange + offset);
        int mark = this.nextReachMark();

        this.reach(row * topology.getColumnCount() + column, 0, mark, recipients);

        for (int distance = 1; distance <= ringCount; distance++) {
            for (int index = 0; index < topology.getRingCellCount(distance); index++) {
                int ringColumn = topology.getRingColumn(column, row, distance, index);
                int ringRow = topology.getRingRow(column, row, distance, index);

                if (!topology.contains(ringColumn, ringRow)) {
                    continue;
                }

                int cell = ringRow * topology.getColumnCount() + ringColumn;
                long distanceSquared = IntegerMathUtils.getSquaredDistance(x, y, topology.getCenterX(ringColumn, ringRow),
                                                                           topology.getCenterY(ringColumn, ringRow));

                if (distanceSquared <= rangeSquared && this.cellElevations[cell] <= elevation &&
                    this.isReachedInside(topology, ringColumn, ringRow, distance, mark)) {
                    this.reach(cell, distance, mark, recipients);
                }
            }
        }
    }

    /**
     * Sets whether a unit is cloaked: hidden from the players that do not detect it.
     *
     * @param unit    the unit
     * @param cloaked whether the unit is cloaked
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void setCloaked(@NotNull Unit unit, boolean cloaked) {
        requireAttached(this.units);

        this.cloaked.set(unit.getIndex(), cloaked);
    }

    /**
     * Runs this phase of the current tick.
     * <p>
     * Hides every cell, reveals the sight of every unit in pool order, then detects every cloaked unit in pool order.
     *
     * @param game the game
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void run(@NotNull Game game) {
        EntityPool<Unit> pool = requireAttached(this.units);

        Arrays.fill(this.visible, 0L);

        for (Unit unit = pool.getFirstUsed(); unit != null; unit = pool.getNextUsed(unit)) {
            this.updateSight(unit);
        }

        for (Unit unit = pool.getFirstUsed(); unit != null; unit = pool.getNextUsed(unit)) {
            int start = unit.getIndex() * this.wordCount;

            Arrays.fill(this.detections, start, start + this.wordCount, 0L);

            if (this.cloaked.get(unit.getIndex())) {
                this.detect(pool, unit);
            }
        }
    }

    /**
     * Mixes this part of the simulation state into the hash, as the pass of a scope holds it.
     * <p>
     * Mixes the visible words of every cell, the explored words of every cell, then the detection words of every pool slot of the unit pool.
     *
     * @param hash  the hash being computed
     * @param scope the scope of the pass, {@link StateScope#SHARED} for the shared state hash or {@link StateScope#MACHINE} for the full one
     */
    @Override
    public void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope) {
        for (long word : this.visible) {
            hash.mixLong(word);
        }

        for (long word : this.explored) {
            hash.mixLong(word);
        }

        for (long word : this.detections) {
            hash.mixLong(word);
        }
    }

    /**
     * Tests whether this part can write its state concurrently with the other parts of its game that answer {@code true}
     * ({@link StateSnapshotBuffer#capture}). Such a part's {@link #writeSnapshot} only reads, or changes
     * only state that no other part's {@link #writeSnapshot}, {@link StateHashContributor#contributeStateHash} or getter reads, and writes the same
     * values on any thread. It never runs while the game runs a tick or while the same part writes its state for another capture. A part made of
     * other contributors answers for them too ({@link SnapshotContributor#isConcurrentCaptureReady}). A part that answers {@code false} is written
     * alone, after every part before it and before every part after it, as a single writer writes it.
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
     * Writes the visible and explored words of the cells and the detection words of the pool slots of the unit pool.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        writer.writeLongs(this.visible);
        writer.writeLongs(this.explored);
        writer.writeLongs(this.detections);
    }

    /**
     * Reads this part of the simulation state back, replacing the current values.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early or its values do not fit this part
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        reader.readLongs(this.visible);
        reader.readLongs(this.explored);
        reader.readLongs(this.detections);
    }

    /**
     * Links the walk cells whose centers lie in each cell of the topology, in walk cell order.
     */
    private void linkWalkCells(@NotNull GridTopology walkCells, @NotNull GridTopology topology) {
        int walkColumnCount = walkCells.getColumnCount();

        Arrays.fill(this.firstWalkCells, NO_WALK_CELL);

        for (int walkCell = this.nextWalkCells.length - 1; walkCell >= 0; walkCell--) {
            int walkColumn = walkCell % walkColumnCount;
            int walkRow = walkCell / walkColumnCount;
            int cell = this.findCell(walkCells.getCenterX(walkColumn, walkRow), walkCells.getCenterY(walkColumn, walkRow));

            if (cell >= 0) {
                this.nextWalkCells[walkCell] = this.firstWalkCells[cell];
                this.firstWalkCells[cell]    = walkCell;
            } else {
                this.nextWalkCells[walkCell] = NO_WALK_CELL;
            }
        }
    }

    /**
     * Returns the elevation of a cell of the topology: the highest elevation of the walk cells whose centers lie in it, {@code 0} without one.
     */
    private int findCellElevation(@NotNull GameTerrain attachedTerrain, int cell) {
        int walkColumnCount = attachedTerrain.getWalkGrid().getColumnCount();
        int elevation = 0;

        for (int walkCell = this.firstWalkCells[cell]; walkCell != NO_WALK_CELL; walkCell = this.nextWalkCells[walkCell]) {
            elevation = Math.max(elevation, attachedTerrain.getElevation(walkCell % walkColumnCount, walkCell / walkColumnCount));
        }

        return elevation;
    }

    private int nextElevationMark() {
        this.elevationMark++;

        if (this.elevationMark == Integer.MAX_VALUE) {
            Arrays.fill(this.elevationMarks, 0);
            this.elevationMark = 1;
        }

        return this.elevationMark;
    }

    /**
     * Resizes the detection words to the unit pool's capacity; the units of added pool slots are detected by nobody.
     */
    private void resizeDetections(@NotNull EntityPool<?> pool, int previousCapacity) {
        this.detections = Arrays.copyOf(this.detections, Math.multiplyExact(pool.getCapacity() + 1, this.wordCount));
    }

    /**
     * Reveals a cell to the recipients of a sight and marks it reached on its ring.
     */
    private void reach(int cell, int distance, int mark, @NotNull PlayerSet recipients) {
        int start = cell * this.wordCount;

        this.reachMarks[cell] = mark;
        this.reachRings[cell] = distance;

        for (int word = 0; word < this.wordCount; word++) {
            this.visible[start + word] |= recipients.getWord(word);
            this.explored[start + word] |= recipients.getWord(word);
        }
    }

    /**
     * Checks whether a neighbour of a cell on an inner ring of the current sight was reached.
     */
    private boolean isReachedInside(@NotNull GridTopology topology, int column, int row, int distance, int mark) {
        for (int neighbour = 0; neighbour < topology.getNeighbourCount(); neighbour++) {
            int neighbourColumn = topology.getNeighbourColumn(column, row, neighbour);
            int neighbourRow = topology.getNeighbourRow(column, row, neighbour);

            if (!topology.contains(neighbourColumn, neighbourRow)) {
                continue;
            }

            int cell = neighbourRow * topology.getColumnCount() + neighbourColumn;

            if (this.reachMarks[cell] == mark && this.reachRings[cell] < distance) {
                return true;
            }
        }

        return false;
    }

    private int nextReachMark() {
        this.reachMark++;

        if (this.reachMark == Integer.MAX_VALUE) {
            Arrays.fill(this.reachMarks, 0);
            this.reachMark = 1;
        }

        return this.reachMark;
    }

    /**
     * Adds to the detection words of a cloaked unit the vision recipients of the owner of every complete detector whose sight range reaches it.
     */
    private void detect(@NotNull EntityPool<Unit> pool, @NotNull Unit unit) {
        GameContent attachedContent = requireAttached(this.content);
        PlayerRelations attachedRelations = requireAttached(this.relations);
        int start = unit.getIndex() * this.wordCount;

        for (Unit detector = pool.getFirstUsed(); detector != null; detector = pool.getNextUsed(detector)) {
            UnitType type = detector.getType();
            Player owner = detector.getOwner();

            if (type == null || owner == null || !detector.isComplete() ||
                !attachedContent.getTable(UnitType.KIND).has(UnitProperties.TAGS, type, UnitTag.DETECTOR)) {
                continue;
            }

            if (IntegerMathUtils.isWithinDistance(unit.getPositionX(), unit.getPositionY(), detector.getPositionX(), detector.getPositionY(),
                                                  this.getSightRange(detector))) {
                PlayerSet recipients = attachedRelations.getVisionRecipients(owner);

                for (int word = 0; word < this.wordCount; word++) {
                    this.detections[start + word] |= recipients.getWord(word);
                }
            }
        }
    }

    private boolean hasBit(long @NotNull [] words, int index, @NotNull Player player) {
        int playerIndex = player.getIndex();

        return (words[index * this.wordCount + playerIndex / PlayerSet.WORD_SIZE] & 1L << (playerIndex % PlayerSet.WORD_SIZE)) != 0L;
    }

    private int findCell(int x, int y) {
        GridTopology topology = requireAttached(this.cells);
        int column = topology.findColumn(x, y);
        int row = topology.findRow(x, y);

        return topology.contains(column, row) ? row * topology.getColumnCount() + column : -1;
    }
}
