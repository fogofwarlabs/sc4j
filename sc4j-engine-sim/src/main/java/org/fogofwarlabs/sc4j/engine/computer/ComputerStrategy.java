package org.fogofwarlabs.sc4j.engine.computer;

import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.jetbrains.annotations.NotNull;

/**
 * Decides one part of what a computer player does, as part of a {@link StandardComputerController}. A strategy belongs to one computer player
 * and acts through its {@link ComputerContext}.
 * <p>
 * A strategy with state between decisions implements {@link StateHashContributor} and {@link SnapshotContributor}; the controller mixes and
 * writes it with its own state.
 * <p>
 * {@link #decide} depends only on the simulation state and the game's random generator, visits units in pool order and allocates nothing per
 * decision.
 */
@FunctionalInterface
public interface ComputerStrategy {
    /**
     * Makes this strategy's part of one decision of the computer player.
     *
     * @param context what the computer player knows and acts through, refreshed for this decision
     */
    void decide(@NotNull ComputerContext context);
}
