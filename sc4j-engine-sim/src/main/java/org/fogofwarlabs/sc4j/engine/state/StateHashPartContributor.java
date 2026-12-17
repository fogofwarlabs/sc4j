package org.fogofwarlabs.sc4j.engine.state;

import org.jetbrains.annotations.NotNull;

/**
 * Represents a part of the simulation state that also names the parts of its own hash in a state hash breakdown ({@link StateHashBreakdown}).
 * <p>
 * The game asks a system for its parts only while it builds a detailed breakdown, after the system's own part: a shared system for the shared
 * state hash ({@link org.fogofwarlabs.sc4j.engine.game.Game#computeDetailedSharedStateHashBreakdown()}), every system for the full one
 * ({@link org.fogofwarlabs.sc4j.engine.game.Game#computeDetailedStateHashBreakdown()}); the state hashes do not take them. Each part is hashed
 * alone as the pass of the breakdown holds it ({@link StateHashParts#add}, {@link StateHashParts#getScope()}), so the parts that differ between
 * two machines name the values that differ. The determinism contract of {@link StateHashContributor} applies to every part.
 */
public interface StateHashPartContributor extends StateHashContributor {
    /**
     * Adds the named parts of this part's hash to a breakdown under construction.
     *
     * @param parts the parts of the breakdown
     */
    void contributeStateHashParts(@NotNull StateHashParts parts);
}
