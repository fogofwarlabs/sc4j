package org.fogofwarlabs.sc4j.engine.trigger;

import org.fogofwarlabs.sc4j.engine.map.WorldRegion;
import org.jetbrains.annotations.NotNull;

/**
 * Holds where a game moved the regions its triggers move, such as a location an action centres on a unit: a region of a map is shared by every
 * game of the map and never changes ({@link WorldRegion}), so each game keeps its moved bounds here. The engine default is
 * {@link StandardTriggerRegions}, which moves the regions of a list by an offset; a game may supply its own, for example regions that live in its
 * own memory and that it keeps on the map, whose state hash and snapshot its own state covers.
 * <p>
 * The engine conditions and actions read every region through {@link #resolve} on every run ({@link TriggerContext#resolveRegion}), so a moved
 * region selects and creates units at its new place.
 * <p>
 * Determinism contract: the bounds change only through {@link #move} and the restore of the game's state, at a point of a tick; the listeners
 * hear every change in registration order ({@link #addChangeListener}), a restore once for each region it moved. {@link #resolve} and
 * {@link #move} allocate nothing, and the regions are part of the state hash and the snapshot of whoever stores them.
 */
public interface TriggerRegions {
    /**
     * Returns a region as the game has it now: for a region the game moves, the region with its current bounds, which reads them on every
     * query; any other region itself.
     *
     * @param region the region as the map names it
     * @return the region with its current bounds
     */
    @NotNull WorldRegion resolve(@NotNull WorldRegion region);

    /**
     * Checks whether the game moves a region.
     *
     * @param region the region as the map names it
     * @return {@code true} if {@link #move} moves the region, {@code false} otherwise
     */
    boolean isMovable(@NotNull WorldRegion region);

    /**
     * Moves a region so that its centre lies at a point, keeping its shape and extent, and tells the listeners if its bounds changed.
     *
     * @param region  the region as the map names it
     * @param centerX the x coordinate of the new centre
     * @param centerY the y coordinate of the new centre
     * @throws IllegalArgumentException if the game does not move the region
     */
    void move(@NotNull WorldRegion region, int centerX, int centerY);

    /**
     * Adds a receiver of the moves; it hears each move after the receivers added before it.
     *
     * @param listener the receiver
     */
    void addChangeListener(@NotNull RegionChangeListener listener);

    /**
     * Removes a receiver of the moves; a receiver that was not added is ignored.
     *
     * @param listener the receiver
     */
    void removeChangeListener(@NotNull RegionChangeListener listener);
}
