package org.fogofwarlabs.sc4j.engine.trigger;

import org.fogofwarlabs.sc4j.engine.map.WorldRegion;
import org.jetbrains.annotations.NotNull;

/**
 * Hears that a game moved a region ({@link TriggerRegions#addChangeListener}), for example to update what a client draws of the region or what
 * a system derives from it.
 */
@FunctionalInterface
public interface RegionChangeListener {
    /**
     * Called after a game moved a region, by an action or by the restore of its state.
     *
     * @param region  the region as the map names it
     * @param current the region with its new bounds ({@link TriggerRegions#resolve})
     */
    void onRegionChanged(@NotNull WorldRegion region, @NotNull WorldRegion current);
}
