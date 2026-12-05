package org.fogofwarlabs.sc4j.engine.trigger;

import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;

/**
 * Creates the running trigger of a trigger and a player when the standard trigger system is attached
 * ({@link StandardTriggerSystem.Builder#setRunningTriggerFactory}): a game that keeps the execution state of its triggers in its own memory returns
 * a {@link RunningTrigger} over that memory, found by the trigger, its index and the player.
 * <p>
 * Determinism contract: the factory is called once per trigger and player, in run order; what it returns depends only on its arguments and the
 * game state.
 */
@FunctionalInterface
public interface RunningTriggerFactory {
    /**
     * Creates the running trigger of a trigger for a player.
     *
     * @param trigger      the trigger
     * @param triggerIndex the index of the trigger in the system's trigger list
     * @param player       the player it runs for
     * @return the created running trigger
     */
    @NotNull RunningTrigger create(@NotNull Trigger trigger, int triggerIndex, @NotNull Player player);
}
