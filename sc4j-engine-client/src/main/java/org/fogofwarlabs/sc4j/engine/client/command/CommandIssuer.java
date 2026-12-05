package org.fogofwarlabs.sc4j.engine.client.command;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.KeyBindingTable;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.function.Consumer;

/**
 * Translates the local player's input into commands for the selected units, the input to command step of an RTS client, and issues the
 * commands of the {@link CommandAction}s it runs ({@link #submit}). A game screen hands it the input events of its route ({@link #handleInput});
 * a command display runs actions through it ({@link #run}) and binds their hotkeys in its key bindings ({@link #getBindings}); the screen reads
 * the pending targeted action ({@link #getPendingAction}) for the cursor and the placement footprint and hands it the action of a right press
 * on the map ({@link #setDefaultAction}) and the receiver of refusals ({@link #setRefusalListener}). The engine default is the
 * {@link StandardCommandIssuer}; a game whose input to command rules are its own supplies an issuer of its own.
 * <p>
 * An issuer without player (an observer or a replay viewer) issues nothing.
 */
public interface CommandIssuer {
    /**
     * @return the local player who issues the commands, or {@code null} for an observer
     */
    @Nullable Player getPlayer();

    /**
     * Returns the local player who issues the commands, for an action that runs: the issuer runs no action without player.
     *
     * @return the local player
     * @throws IllegalStateException if the issuer has no player
     */
    default @NotNull Player requirePlayer() {
        Player current = this.getPlayer();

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
    @Nullable CommandAction getDefaultAction();

    /**
     * Sets the action of a right press on the map.
     *
     * @param defaultAction the action, or {@code null} if a right press issues nothing
     */
    void setDefaultAction(@Nullable CommandAction defaultAction);

    /**
     * @return the receiver of the refusals of the actions the player tries to run, or {@code null} for none
     */
    @Nullable Consumer<@NotNull ActionVerdict> getRefusalListener();

    /**
     * Sets the receiver of the refusals of the actions the player tries to run, for example to show a message.
     *
     * @param refusalListener the receiver, or {@code null} for none
     */
    void setRefusalListener(@Nullable Consumer<@NotNull ActionVerdict> refusalListener);

    /**
     * @return the targeted action waiting for its target, or {@code null}
     */
    @Nullable CommandAction getPendingAction();


    /**
     * Submits one command of the local player to the receiver of the commands; an observer's issuer submits nothing.
     *
     * @param <C>     the command class
     * @param type    the command type
     * @param command the command
     */
    <C> void submit(@NotNull CommandType<C> type, @NotNull C command);

    /**
     * Runs an action for the selected units: an action without a target issues its commands now, a targeted one becomes the pending action;
     * an action the player cannot run now does neither, and its refused verdict goes to the refusal listener. A key binding or a command card
     * button calls it.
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
     * the pending action and a right press on the map the default action.
     *
     * @param event the event
     * @return {@code true} if the event ran, issued or cancelled an action or a pending action refused the target, {@code false} otherwise
     */
    boolean handleInput(@NotNull InputEvent event);
}
