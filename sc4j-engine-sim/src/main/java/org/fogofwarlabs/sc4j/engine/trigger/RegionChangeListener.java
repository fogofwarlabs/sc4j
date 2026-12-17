package org.fogofwarlabs.sc4j.engine.trigger;

import org.fogofwarlabs.sc4j.engine.map.WorldRegion;
import org.jetbrains.annotations.NotNull;

/**
 * Receives the region moves of a game ({@link TriggerRegions#addChangeListener}).
 */
@FunctionalInterface
public interface RegionChangeListener {
    /**
     * Called after a region is moved by an action or a state restore.
     *
     * @param region  the region as the map names it
     * @param current the region with its new bounds ({@link TriggerRegions#resolve})
     */
    void onRegionChanged(@NotNull WorldRegion region, @NotNull WorldRegion current);
}
