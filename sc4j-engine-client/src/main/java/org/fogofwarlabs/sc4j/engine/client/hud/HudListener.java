package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Receives the player's HUD actions and the local player's production waits, for feedback such as sounds and messages.
 */
public interface HudListener {
    /**
     * Called when a press on a HUD button runs it: a command card button or a queue slot.
     */
    default void onButtonPressed() {
    }

    /**
     * Called when the player's input changed the selection and units are selected. Selection changes by the game are not reported.
     *
     * @param units the selected units in selection order, a read-only view that changes with the selection
     */
    default void onUnitsSelected(@NotNull List<@NotNull Unit> units) {
    }

    /**
     * Called when an action the player runs by a button or a hotkey is refused.
     *
     * @param refusal the refused verdict of the game's rules
     * @param message the refusal as a short message line in the HUD's locale, for example {@code Not enough Gold.}
     */
    default void onCommandRefused(@NotNull ActionVerdict refusal, @NotNull String message) {
    }

    /**
     * Called when the front entry of a producer of the local player starts waiting
     * ({@link org.fogofwarlabs.sc4j.engine.client.view.ProductionView#getWaitingVerdict}), once per producer and wait and for at most one producer
     * per update.
     *
     * @param producer the producer
     * @param refusal  the refused verdict of the wait, for example a missing capacity
     * @param message  the wait as a short message line in the HUD's locale, for example {@code Not enough Supply.}
     */
    default void onProductionWaiting(@NotNull Unit producer, @NotNull ActionVerdict refusal, @NotNull String message) {
    }
}
