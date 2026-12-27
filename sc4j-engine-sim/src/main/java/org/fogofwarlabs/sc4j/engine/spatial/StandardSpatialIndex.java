package org.fogofwarlabs.sc4j.engine.spatial;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.entity.pool.PoolCapacityListener;
import org.fogofwarlabs.sc4j.engine.event.EventBus;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.lifecycle.*;
import org.fogofwarlabs.sc4j.engine.map.MapModel;
import org.fogofwarlabs.sc4j.engine.rules.StandardRuleset;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.Arrays;

/**
 * Indexes the units of the game's unit pool in a uniform grid of square buckets: the {@link SpatialIndex} of the standard ruleset
 * ({@link StandardRuleset}). The engine default, which a game definition registers when the mod registers none, is
 * {@link ScanningSpatialIndex}. A unit lies in the bucket of its position; the buckets cover the world bounds of
 * the game's map ({@link MapModel#getTopology()}), or {@value #DEFAULT_COVERAGE} world units square without a map, and a position outside them
 * lies in the nearest edge bucket. A query scans the buckets its area reaches, widened by the largest extents of the indexed units, and tests
 * the unit bounds there ({@link Game#getUnitBounds()}).
 * {@snippet :
 * builder.useSystem(SpatialIndex.KEY, context -> new StandardSpatialIndex());
 *}
 * <p>
 * The index inserts spawned units, removes removed units and reinserts units that change type ({@link UnitSpawnedEvent}, {@link UnitRemovedEvent},
 * {@link UnitTypeChangedEvent}). It removes a unit that leaves the map ({@link UnitEnteredContainerEvent}) and inserts it when it comes back
 * ({@link UnitExitedContainerEvent}); a unit off the map is not in the index. It follows the unit pool's capacity ({@link PoolCapacityListener}).
 * <p>
 * Determinism contract: a query visits the buckets row by row from the top, each row from the left, and the units of a bucket in ascending pool
 * slot order; a rectangle query returns the accepted units in that order, a nearest query the first nearest one by the Euclidean distance between
 * the point and the unit's bounds. Queries change no simulation state, draw no random value and allocate nothing. The index contributes nothing
 * to the state hash; the snapshot holds the bucket of every unit.
 */
public class StandardSpatialIndex implements SpatialIndex, SnapshotContributor {
    /**
     * The side of a bucket in world units when the mod names none.
     */
    public static final int DEFAULT_BUCKET_SIZE = 128;
    /**
     * The side in world units of the square the buckets cover in a game without a map.
     */
    public static final int DEFAULT_COVERAGE = 4096;

    /**
     * The slot that ends the unit list of a bucket.
     */
    private static final int NO_SLOT = 0;
    /**
     * The bucket of a slot whose unit the index does not hold.
     */
    private static final int NOT_INDEXED = -1;

    private static <T> @NotNull T requireAttached(@Nullable T value) {
        if (value == null) {
            throw Exceptions.newIllegalStateException("The standard spatial index is not attached.");
        }

        return value;
    }

    private final int bucketSize;

    private @Nullable EntityPool<Unit> units;
    private @Nullable UnitBounds bounds;

    private int columnCount;
    private int rowCount;

    private int @NotNull [] firstSlots;
    private int @NotNull [] buckets;
    private int @NotNull [] nextSlots;
    private int @NotNull [] lastSlots;

    private int leftExtent;
    private int topExtent;
    private int rightExtent;
    private int bottomExtent;

    /**
     * Creates a {@link StandardSpatialIndex} instance with buckets of {@value #DEFAULT_BUCKET_SIZE} world units.
     */
    public StandardSpatialIndex() {
        this(DEFAULT_BUCKET_SIZE);
    }

    /**
     * Creates a {@link StandardSpatialIndex} instance.
     *
     * @param bucketSize the side of a bucket in world units, at least {@code 1}
     * @throws IllegalArgumentException if the bucket size is below {@code 1}
     */
    public StandardSpatialIndex(int bucketSize) {
        if (bucketSize < 1) {
            throw Exceptions.newIllegalArgumentException("The bucket size {0} is below 1.", bucketSize);
        }

        this.bucketSize = bucketSize;

        this.units  = null;
        this.bounds = null;

        this.columnCount = 0;
        this.rowCount    = 0;

        this.firstSlots = new int[0];
        this.buckets    = new int[0];
        this.nextSlots  = new int[0];
        this.lastSlots  = new int[0];

        this.leftExtent   = 0;
        this.topExtent    = 0;
        this.rightExtent  = 0;
        this.bottomExtent = 0;
    }

    /**
     * @return the side of a bucket in world units
     */
    public int getBucketSize() {
        return this.bucketSize;
    }


    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     * <p>
     * Binds the unit pool and the unit bounds, creates the buckets over the map's world bounds, registers a capacity listener on the unit pool and
     * listens to the units that leave and come back onto the map.
     * <p>
     * Registers this system as a part of the game's state under the name of its key.
     *
     * @param game the game
     */
    @Override
    public void attach(@NotNull Game game) {
        MapModel map = game.findMap();
        int worldWidth = map != null ? map.getTopology().getWorldWidth() : DEFAULT_COVERAGE;
        int worldHeight = map != null ? map.getTopology().getWorldHeight() : DEFAULT_COVERAGE;

        this.units  = game.getPool(Unit.KIND);
        this.bounds = game.getUnitBounds();

        this.columnCount = Math.max(Math.ceilDiv(worldWidth, this.bucketSize), 1);
        this.rowCount    = Math.max(Math.ceilDiv(worldHeight, this.bucketSize), 1);

        this.firstSlots = new int[this.columnCount * this.rowCount];
        this.buckets    = new int[this.units.getCapacity() + 1];
        this.nextSlots  = new int[this.units.getCapacity() + 1];
        this.lastSlots  = new int[this.columnCount * this.rowCount];

        Arrays.fill(this.buckets, NOT_INDEXED);

        this.units.addCapacityListener(this::resizeSlots);

        game.addStateContributor(SpatialIndex.KEY.getName(), this, StateScope.SHARED);

        EventBus events = game.getEvents();

        events.addListener(UnitSpawnedEvent.TYPE, this::onUnitSpawned);
        events.addListener(UnitTypeChangedEvent.TYPE, this::onUnitTypeChanged);
        events.addListener(UnitRemovedEvent.TYPE, this::onUnitRemoved);
        events.addListener(UnitEnteredContainerEvent.TYPE, this::onUnitEnteredContainer);
        events.addListener(UnitExitedContainerEvent.TYPE, this::onUnitExitedContainer);
    }

    /**
     * Adds a unit with its current bounds.
     *
     * @param unit the unit
     * @throws IllegalStateException if the system is not attached or the index holds the unit
     */
    @Override
    public void insert(@NotNull Unit unit) {
        UnitBounds attachedBounds = requireAttached(this.bounds);
        int slot = this.toSlot(unit);

        if (this.buckets[slot] != NOT_INDEXED) {
            throw Exceptions.newIllegalStateException("The spatial index holds the unit {0} already.", unit.getIndex());
        }

        this.leftExtent   = Math.max(this.leftExtent, unit.getPositionX() - attachedBounds.getLeft(unit));
        this.topExtent    = Math.max(this.topExtent, unit.getPositionY() - attachedBounds.getTop(unit));
        this.rightExtent  = Math.max(this.rightExtent, attachedBounds.getRight(unit) - unit.getPositionX());
        this.bottomExtent = Math.max(this.bottomExtent, attachedBounds.getBottom(unit) - unit.getPositionY());

        this.link(slot, this.findBucket(unit.getPositionX(), unit.getPositionY()));
    }

    /**
     * Removes a unit.
     *
     * @param unit the unit
     * @throws IllegalStateException if the system is not attached or the index does not hold the unit
     */
    @Override
    public void remove(@NotNull Unit unit) {
        int slot = this.toSlot(unit);

        if (this.buckets[slot] == NOT_INDEXED) {
            throw Exceptions.newIllegalStateException("The spatial index does not hold the unit {0}.", unit.getIndex());
        }

        this.unlink(slot);
    }

    /**
     * Inserts the unit with its bounds.
     *
     * @param event the event of the spawned unit
     * @throws IllegalStateException if the system is not attached or the index holds the unit
     */
    protected void onUnitSpawned(@NotNull UnitSpawnedEvent event) {
        this.insert(event.getUnit());
    }

    /**
     * Removes a unit on the map.
     *
     * @param event the event of the removed unit
     * @throws IllegalStateException if the system is not attached or the index does not hold the unit on the map
     */
    protected void onUnitRemoved(@NotNull UnitRemovedEvent event) {
        Unit unit = event.getUnit();

        if (unit.isInWorld()) {
            this.remove(unit);
        }
    }

    /**
     * Removes a unit on the map and inserts it with the bounds of its new type.
     *
     * @param event the event of the unit with its new type
     * @throws IllegalStateException if the system is not attached or the index does not hold the unit on the map
     */
    protected void onUnitTypeChanged(@NotNull UnitTypeChangedEvent event) {
        Unit unit = event.getUnit();

        if (unit.isInWorld()) {
            this.remove(unit);
            this.insert(unit);
        }
    }

    /**
     * Removes the unit, which left the map.
     *
     * @param event the event of the unit that left the map
     * @throws IllegalStateException if the system is not attached or the index does not hold the unit
     */
    protected void onUnitEnteredContainer(@NotNull UnitEnteredContainerEvent event) {
        this.remove(event.getUnit());
    }

    /**
     * Inserts the unit, which came back onto the map, with its bounds.
     *
     * @param event the event of the unit that came back onto the map
     * @throws IllegalStateException if the system is not attached or the index holds the unit
     */
    protected void onUnitExitedContainer(@NotNull UnitExitedContainerEvent event) {
        this.insert(event.getUnit());
    }

    /**
     * Moves a unit in the index by the displacement of its position; the unit has already moved. Its size is unchanged.
     *
     * @param unit             the unit
     * @param horizontalChange the horizontal displacement
     * @param verticalChange   the vertical displacement
     * @throws IllegalStateException if the system is not attached or the index does not hold the unit
     */
    @Override
    public void relocate(@NotNull Unit unit, int horizontalChange, int verticalChange) {
        int slot = this.toSlot(unit);
        int bucket = this.findBucket(unit.getPositionX(), unit.getPositionY());

        if (this.buckets[slot] == NOT_INDEXED) {
            throw Exceptions.newIllegalStateException("The spatial index does not hold the unit {0}.", unit.getIndex());
        }

        if (this.buckets[slot] != bucket) {
            this.unlink(slot);
            this.link(slot, bucket);
        }
    }

    /**
     * Finds the units whose bounds intersect a rectangle. The result is cleared first and collects the accepted units in
     * index order up to its capacity.
     *
     * @param left   the left edge
     * @param top    the top edge
     * @param right  the right edge
     * @param bottom the bottom edge
     * @param filter selects the returned units
     * @param result receives the units
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void findInRectangle(int left, int top, int right, int bottom, @NotNull UnitFilter filter, @NotNull UnitList result) {
        EntityPool<Unit> pool = requireAttached(this.units);
        UnitBounds attachedBounds = requireAttached(this.bounds);
        int firstColumn = this.findColumn((long) left - this.rightExtent);
        int lastColumn = this.findColumn((long) right + this.leftExtent);
        int firstRow = this.findRow((long) top - this.bottomExtent);
        int lastRow = this.findRow((long) bottom + this.topExtent);
        int indexOffset = pool.getIndexBase() - 1;

        result.clear();

        for (int row = firstRow; row <= lastRow; row++) {
            for (int column = firstColumn; column <= lastColumn; column++) {
                for (int slot = this.firstSlots[row * this.columnCount + column]; slot != NO_SLOT; slot = this.nextSlots[slot]) {
                    Unit unit = pool.get(slot + indexOffset);

                    if (attachedBounds.getLeft(unit) > right || attachedBounds.getRight(unit) < left ||
                        attachedBounds.getTop(unit) > bottom || attachedBounds.getBottom(unit) < top || !filter.accepts(unit)) {
                        continue;
                    }

                    if (!result.add(unit)) {
                        return;
                    }
                }
            }
        }
    }

    /**
     * Finds the unit nearest to a point, measured between the point and the unit bounds.
     * <p>
     * The distance is the Euclidean distance from the point to the nearest point of the unit's bounds, {@code 0} inside them.
     *
     * @param x               the x coordinate of the point
     * @param y               the y coordinate of the point
     * @param maximumDistance the largest distance searched
     * @param filter          selects the candidate units
     * @return the nearest accepted unit, the first in index order among equally near ones, or {@code null} if none is within the distance
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public @Nullable Unit findNearest(int x, int y, int maximumDistance, @NotNull UnitFilter filter) {
        EntityPool<Unit> pool = requireAttached(this.units);
        UnitBounds attachedBounds = requireAttached(this.bounds);
        int firstColumn = this.findColumn((long) x - maximumDistance - this.rightExtent);
        int lastColumn = this.findColumn((long) x + maximumDistance + this.leftExtent);
        int firstRow = this.findRow((long) y - maximumDistance - this.bottomExtent);
        int lastRow = this.findRow((long) y + maximumDistance + this.topExtent);
        long bestDistance = (long) maximumDistance * maximumDistance;
        int indexOffset = pool.getIndexBase() - 1;
        Unit nearest = null;

        for (int row = firstRow; row <= lastRow; row++) {
            for (int column = firstColumn; column <= lastColumn; column++) {
                for (int slot = this.firstSlots[row * this.columnCount + column]; slot != NO_SLOT; slot = this.nextSlots[slot]) {
                    Unit unit = pool.get(slot + indexOffset);
                    long horizontal = Math.max(0L, Math.max((long) attachedBounds.getLeft(unit) - x, (long) x - attachedBounds.getRight(unit)));
                    long vertical = Math.max(0L, Math.max((long) attachedBounds.getTop(unit) - y, (long) y - attachedBounds.getBottom(unit)));
                    long distance = horizontal * horizontal + vertical * vertical;

                    if (distance > bestDistance || nearest != null && distance == bestDistance || !filter.accepts(unit)) {
                        continue;
                    }

                    bestDistance = distance;
                    nearest      = unit;
                }
            }
        }

        return nearest;
    }

    /**
     * Tests whether this part can write its state concurrently with the other parts of its game that answer {@code true}
     * ({@link StateSnapshotBuffer#capture}). Such a part's {@link #writeSnapshot} only reads, or
     * changes only state that no other part's {@link #writeSnapshot},
     * {@link StateHashContributor#contributeStateHash} or getter reads, and writes the same values on any thread.
     * It never runs while the game runs a tick or while the same part writes its state for another capture. A part made of other contributors
     * answers for them too ({@link SnapshotContributor#isConcurrentCaptureReady}). A part that answers {@code false} is written alone, after
     * every part before it and before every part after it, as a single writer writes it.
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
     * Writes this part of the simulation state: the largest extents of the indexed units and the bucket of every unit slot.
     *
     * @param writer the writer of the snapshot
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        requireAttached(this.units);

        writer.writeInt(this.leftExtent);
        writer.writeInt(this.topExtent);
        writer.writeInt(this.rightExtent);
        writer.writeInt(this.bottomExtent);
        writer.writeInts(this.buckets);
    }

    /**
     * Reads this part of the simulation state back, replacing the current values: the extents and the buckets. The bucket unit lists are rebuilt
     * in ascending slot order.
     *
     * @param reader the reader of the snapshot
     * @throws IOException           if the snapshot ends early, holds another slot count or a bucket outside the grid
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        requireAttached(this.units);

        this.leftExtent   = reader.readInt();
        this.topExtent    = reader.readInt();
        this.rightExtent  = reader.readInt();
        this.bottomExtent = reader.readInt();

        reader.readInts(this.buckets);

        Arrays.fill(this.firstSlots, NO_SLOT);
        Arrays.fill(this.lastSlots, NO_SLOT);

        for (int slot = 1; slot < this.buckets.length; slot++) {
            int bucket = this.buckets[slot];

            this.nextSlots[slot] = NO_SLOT;

            if (bucket == NOT_INDEXED) {
                continue;
            }

            if (bucket < 0 || bucket >= this.firstSlots.length) {
                throw Exceptions.newIOException("The state snapshot puts the unit {0} in the bucket {1} of {2}.",
                                                slot, bucket, this.firstSlots.length);
            }

            if (this.lastSlots[bucket] == NO_SLOT) {
                this.firstSlots[bucket] = slot;
            } else {
                this.nextSlots[this.lastSlots[bucket]] = slot;
            }

            this.lastSlots[bucket] = slot;
        }
    }

    /**
     * Returns the slot of a unit: its position in the unit pool, {@code 1} up to the capacity.
     *
     * @throws IllegalStateException if the system is not attached
     */
    private int toSlot(@NotNull Unit unit) {
        return unit.getIndex() - requireAttached(this.units).getIndexBase() + 1;
    }

    /**
     * Resizes the slot arrays to the unit pool's capacity; added slots hold no unit.
     */
    private void resizeSlots(@NotNull EntityPool<?> pool, int previousCapacity) {
        int slotCount = pool.getCapacity() + 1;
        int previousLength = this.buckets.length;

        this.buckets   = Arrays.copyOf(this.buckets, slotCount);
        this.nextSlots = Arrays.copyOf(this.nextSlots, slotCount);

        if (slotCount > previousLength) {
            Arrays.fill(this.buckets, previousLength, slotCount, NOT_INDEXED);
        }
    }

    private int findBucket(int x, int y) {
        return this.findRow(y) * this.columnCount + this.findColumn(x);
    }

    private int findColumn(long x) {
        return (int) Math.clamp(Math.floorDiv(x, this.bucketSize), 0L, this.columnCount - 1L);
    }

    private int findRow(long y) {
        return (int) Math.clamp(Math.floorDiv(y, this.bucketSize), 0L, this.rowCount - 1L);
    }

    /**
     * Inserts a slot into the unit list of a bucket, in ascending slot order.
     */
    private void link(int slot, int bucket) {
        int previous = NO_SLOT;
        int next = this.firstSlots[bucket];

        while (next != NO_SLOT && next < slot) {
            previous = next;
            next     = this.nextSlots[next];
        }

        this.buckets[slot]   = bucket;
        this.nextSlots[slot] = next;

        if (previous == NO_SLOT) {
            this.firstSlots[bucket] = slot;
        } else {
            this.nextSlots[previous] = slot;
        }
    }

    /**
     * Removes a slot from the unit list of its bucket.
     */
    private void unlink(int slot) {
        int bucket = this.buckets[slot];
        int previous = NO_SLOT;
        int current = this.firstSlots[bucket];

        while (current != slot) {
            previous = current;
            current  = this.nextSlots[current];
        }

        if (previous == NO_SLOT) {
            this.firstSlots[bucket] = this.nextSlots[slot];
        } else {
            this.nextSlots[previous] = this.nextSlots[slot];
        }

        this.buckets[slot]   = NOT_INDEXED;
        this.nextSlots[slot] = NO_SLOT;
    }
}
