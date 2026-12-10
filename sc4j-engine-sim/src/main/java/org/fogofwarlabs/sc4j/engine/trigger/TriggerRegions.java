package org.fogofwarlabs.sc4j.engine.trigger;

import org.fogofwarlabs.sc4j.engine.map.WorldRegion;
import org.jetbrains.annotations.NotNull;

/**
 * Holds the current bounds of the map regions a game's triggers move. A map's {@link WorldRegion} never changes; each game keeps its moved
 * bounds here. The engine default is {@link StandardTriggerRegions}.
 * <p>
 * The engine conditions and actions read every region through {@link #resolve} on every run ({@link TriggerContext#resolveRegion}).
 * <p>
 * Determinism contract: the bounds change only through {@link #move} and a state restore. The listeners receive every change in registration
 * order, a restore once per region it moved. {@link #resolve} and {@link #move} allocate nothing; the regions are part of the state hash and
 * the snapshot of whoever stores them.
 */
public interface TriggerRegions {
    /**
     * Returns a region with its current bounds: a view that reads them on every query for a region the game moves, the region itself
     * otherwise.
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
     * Adds a receiver of the moves, called after the receivers added before it.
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
