package org.fogofwarlabs.sc4j.engine.trigger;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.map.WorldRegion;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Moves the regions of a fixed list by an offset: the engine default {@link TriggerRegions}. A moved region keeps its shape and may lie partly
 * off the map. Every other region never moves. The regions are found by identity.
 * <p>
 * Determinism contract: the offsets change only through {@link #move} and {@link #readSnapshot}; the latter notifies the listeners in list
 * order after all offsets are read. Queries and moves allocate nothing. The state hash and the snapshot hold every offset in list order.
 */
public final class StandardTriggerRegions implements TriggerRegions, StateHashContributor, SnapshotContributor {
    /**
     * Reads a region of the list moved by its current offset.
     */
    private static final class MovedRegion implements WorldRegion {
        private final @NotNull WorldRegion region;

        private int offsetX;
        private int offsetY;
        private boolean restored;

        private MovedRegion(@NotNull WorldRegion region) {
            this.region = region;

            this.offsetX  = 0;
            this.offsetY  = 0;
            this.restored = false;
        }

        /**
         * @return the x coordinate of the point units are created at in the region, usually its center
         */
        @Override
        public int getCenterX() {
            return this.region.getCenterX() + this.offsetX;
        }

        /**
         * @return the y coordinate of the point units are created at in the region, usually its center
         */
        @Override
        public int getCenterY() {
            return this.region.getCenterY() + this.offsetY;
        }


        /**
         * Checks whether a point lies in the region moved by the offset.
         *
         * @param x the x coordinate
         * @param y the y coordinate
         * @return {@code true} if the point lies in the moved region, {@code false} otherwise
         */
        @Override
        public boolean contains(int x, int y) {
            return this.region.contains(x - this.offsetX, y - this.offsetY);
        }

        /**
         * @return the text of the region of the list
         */
        @Override
        public @NotNull String toString() {
            return this.region.toString();
        }
    }


    private final @NotNull MovedRegion @NotNull [] regions;
    private final @NotNull List<@NotNull RegionChangeListener> listeners;

    /**
     * Creates a {@link StandardTriggerRegions} instance with every region at offset zero.
     *
     * @param regions the regions the game moves, in a fixed order, each once
     * @throws IllegalArgumentException if a region is listed twice
     */
    public StandardTriggerRegions(@NotNull List<? extends @NotNull WorldRegion> regions) {
        MovedRegion[] created = new MovedRegion[regions.size()];

        for (int index = 0; index < created.length; index++) {
            WorldRegion region = regions.get(index);

            for (int earlier = 0; earlier < index; earlier++) {
                if (created[earlier].region == region) {
                    throw Exceptions.newIllegalArgumentException("The region {0} is listed twice.", region);
                }
            }

            created[index] = new MovedRegion(region);
        }

        this.regions   = created;
        this.listeners = new ArrayList<>();
    }

    /**
     * @return the number of regions the game moves
     */
    public int getCount() {
        return this.regions.length;
    }


    /**
     * Returns a region with its current bounds: a view that reads them on every query for a region the game moves, the region itself
     * otherwise.
     * <p>
     * Every call returns the same view for a region of the list.
     *
     * @param region the region as the map names it
     * @return the region with its current bounds
     */
    @Override
    public @NotNull WorldRegion resolve(@NotNull WorldRegion region) {
        int index = this.indexOf(region);

        return index >= 0 ? this.regions[index] : region;
    }

    /**
     * Checks whether the game moves a region.
     *
     * @param region the region as the map names it
     * @return {@code true} if the region is in the list, {@code false} otherwise
     */
    @Override
    public boolean isMovable(@NotNull WorldRegion region) {
        return this.indexOf(region) >= 0;
    }

    /**
     * Moves a region so that its center lies at a point, keeping its shape and extent, and tells the listeners if its bounds changed.
     *
     * @param region  the region as the map names it
     * @param centerX the x coordinate of the new center
     * @param centerY the y coordinate of the new center
     * @throws IllegalArgumentException if the region is not in the list
     */
    @Override
    public void move(@NotNull WorldRegion region, int centerX, int centerY) {
        int index = this.indexOf(region);

        if (index < 0) {
            throw Exceptions.newIllegalArgumentException("The region {0} does not move.", region);
        }

        MovedRegion moved = this.regions[index];
        int offsetX = centerX - region.getCenterX();
        int offsetY = centerY - region.getCenterY();

        if (offsetX == moved.offsetX && offsetY == moved.offsetY) {
            return;
        }

        moved.offsetX = offsetX;
        moved.offsetY = offsetY;

        this.notifyChanged(moved);
    }

    /**
     * Adds a receiver of the moves, called after the receivers added before it.
     *
     * @param listener the receiver
     */
    @Override
    public void addChangeListener(@NotNull RegionChangeListener listener) {
        this.listeners.add(listener);
    }

    /**
     * Removes a receiver of the moves; a receiver that was not added is ignored.
     *
     * @param listener the receiver
     */
    @Override
    public void removeChangeListener(@NotNull RegionChangeListener listener) {
        this.listeners.remove(listener);
    }

    /**
     * Mixes this part of the simulation state into the hash: the offsets of every region in list order.
     *
     * @param hash  the hash being computed
     * @param scope the scope of the pass, {@link StateScope#SHARED} for the shared state hash or {@link StateScope#MACHINE} for the full one
     */
    @Override
    public void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope) {
        for (MovedRegion moved : this.regions) {
            hash.mix(moved.offsetX).mix(moved.offsetY);
        }
    }

    /**
     * Tests whether this part can write its state concurrently with the other parts of its game that answer {@code true}
     * ({@link org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer#capture}). Such a part's {@link #writeSnapshot} only reads, or changes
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
     * Writes this part of the simulation state: the offsets of every region in list order.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        for (MovedRegion moved : this.regions) {
            writer.writeInt(moved.offsetX);
            writer.writeInt(moved.offsetY);
        }
    }

    /**
     * Reads this part of the simulation state back, replacing the current values, then notifies the listeners of every region whose bounds
     * changed, in list order.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        for (MovedRegion moved : this.regions) {
            int offsetX = reader.readInt();
            int offsetY = reader.readInt();

            moved.restored = offsetX != moved.offsetX || offsetY != moved.offsetY;
            moved.offsetX  = offsetX;
            moved.offsetY  = offsetY;
        }

        for (MovedRegion moved : this.regions) {
            if (moved.restored) {
                moved.restored = false;

                this.notifyChanged(moved);
            }
        }
    }

    private void notifyChanged(@NotNull MovedRegion moved) {
        for (int index = 0; index < this.listeners.size(); index++) {
            this.listeners.get(index).onRegionChanged(moved.region, moved);
        }
    }

    private int indexOf(@NotNull WorldRegion region) {
        for (int index = 0; index < this.regions.length; index++) {
            if (this.regions[index].region == region) {
                return index;
            }
        }

        return -1;
    }
}
