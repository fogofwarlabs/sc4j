package org.fogofwarlabs.sc4j.engine.computer;

import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.jetbrains.annotations.NotNull;

/**
 * Decides one part of what a computer player does: the common form of the strategies a {@link StandardComputerController} is composed of
 * ({@link EconomyStrategy}, {@link BuildStrategy}, {@link ResearchStrategy}, {@link ArmyStrategy}). A strategy belongs to one computer player
 * (its {@link ComputerStrategyFactory} creates it per player); it reads what the player knows and acts through the player actions of its
 * {@link ComputerContext}, like a player's commands.
 * <p>
 * A strategy with state between decisions (for example the size of the next attack wave) implements {@link StateHashContributor} and
 * {@link SnapshotContributor}; the controller mixes and writes it with its own state.
 * <p>
 * Determinism contract: what {@link #decide} does depends only on the game state and the game's random generator; a strategy visits units in
 * pool order and allocates nothing per decision.
 */
@FunctionalInterface
public interface ComputerStrategy {
    /**
     * Makes this strategy's decisions of one decision of the computer player.
     *
     * @param context what the computer player knows and acts through, refreshed for this decision
     */
    void decide(@NotNull ComputerContext context);
}
