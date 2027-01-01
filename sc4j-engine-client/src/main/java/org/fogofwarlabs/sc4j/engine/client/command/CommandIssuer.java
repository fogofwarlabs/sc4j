package org.fogofwarlabs.sc4j.engine.client.command;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.KeyBindingTable;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.simulation.StatePart;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Turns the local player's input into commands for the selected units and submits the commands of the {@link CommandAction}s it runs
 * ({@link #submit}). The engine default is {@link StandardCommandIssuer}.
 * <p>
 * An issuer without a player (an observer or a replay viewer) issues nothing. Its listeners ({@link #addListener}) hear the submitted commands and
 * the refused actions. Its saved values ({@link #saveValues}) hold the pending action.
 */
public interface CommandIssuer extends StatePart {
    /**
     * Receives the commands an issuer submits and the actions it refuses, for feedback such as order marks, sounds and messages.
     */
    interface Listener {
        /**
         * Called when the issuer submitted a command of its player to the command receiver.
         *
         * @param <C>     the command class
         * @param type    the command type
         * @param command the command
         */
        default <C> void onCommandSubmitted(@NotNull CommandType<C> type, @NotNull C command) {
        }

        /**
         * Called when an action the player tries to run is refused.
         *
         * @param refusal the refused verdict
         */
        default void onCommandRefused(@NotNull ActionVerdict refusal) {
        }
    }


    /**
     * @return the local player who issues the commands, or {@code null} for an observer
     */
    @Nullable Player findPlayer();

    /**
     * Returns the local player who issues the commands.
     *
     * @return the local player
     * @throws IllegalStateException if the issuer has no player
     */
    default @NotNull Player requirePlayer() {
        Player current = this.findPlayer();

        if (current == null) {
            throw Exceptions.newIllegalStateException("An observer's issuer issues no command.");
        }

        return current;
    }

    /**
     * @return the player's selection
     */
    @NotNull Selection getSelection();

    /**
     * @return the key bindings of the actions
     */
    @NotNull KeyBindingTable<CommandAction> getBindings();

    /**
     * @return the action of a right press on the map, or {@code null} if a right press issues nothing
     */
    @Nullable CommandAction findDefaultAction();

    /**
     * Sets the action of a right press on the map.
     *
     * @param defaultAction the action, or {@code null} if a right press issues nothing
     */
    void setDefaultAction(@Nullable CommandAction defaultAction);

    /**
     * @return the targeted action waiting for its target, or {@code null} if none
     */
    @Nullable CommandAction findPendingAction();


    /**
     * Adds a listener of the submitted commands and the refused actions, called after the listeners added before it.
     *
     * @param listener the listener
     */
    void addListener(@NotNull Listener listener);

    /**
     * Removes a listener of the submitted commands and the refused actions.
     *
     * @param listener the listener
     * @return {@code true} if the issuer held the listener, {@code false} otherwise
     */
    boolean removeListener(@NotNull Listener listener);


    /**
     * Submits one command of the local player to the command receiver and tells the listeners. An issuer without a player submits nothing.
     *
     * @param <C>     the command class
     * @param type    the command type
     * @param command the command
     */
    <C> void submit(@NotNull CommandType<C> type, @NotNull C command);

    /**
     * Runs an action for the selected units. An action without a target issues its commands at once and a targeted one becomes the pending
     * action; a refused action does neither and its verdict goes to the listeners.
     *
     * @param action the action
     * @param queued whether the commands queue after the units' current orders
     * @return {@code true} if the action ran, waits for its target or was refused, {@code false} if the selection is empty or the issuer has no player
     */
    boolean run(@NotNull CommandAction action, boolean queued);

    /**
     * Drops the pending action.
     *
     * @return {@code true} if an action was pending, {@code false} otherwise
     */
    boolean cancel();

    /**
     * Handles an input event: a bound key runs its action, Escape or a right press cancels the pending action, a left press on the map issues
     * the pending action and a right press on the map issues the default action.
     *
     * @param event the event
     * @return {@code true} if the event ran, issued or cancelled an action or a pending action refused the target, {@code false} otherwise
     */
    boolean handleInput(@NotNull InputEvent event);
}
