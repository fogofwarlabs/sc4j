package org.fogofwarlabs.sc4j.engine.client.command;

import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.client.input.*;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.simulation.StatePart;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Supplier;

/**
 * The engine default {@link CommandIssuer}.
 * <ul>
 * <li>A key press, or a repeat of a repeatable binding, of a bound key runs its {@link CommandAction} ({@link #run}); a targeted action becomes
 * the pending action of the {@link TargetingMode}.</li>
 * <li>With a pending action, a left press on the map ({@link TargetPicker}) issues it at the target, and a right press or Escape cancels it.</li>
 * <li>Without a pending action, a right press on the map issues the default action at the target.</li>
 * </ul>
 * Shift queues the commands after the units' current orders; a binding table that compares {@link #COMPARED_MODIFIERS} runs a bound action with
 * Shift as well. The commands go to the {@link CommandSink} in issue order. No action runs and no default action is issued while the selection is
 * empty, but a pending action is issued even if the selection emptied meanwhile. A refused action ({@link CommandAction#findRefusal}) neither runs
 * nor waits, a pending action that became refused is dropped when it would be issued, and each refused verdict goes to the listeners. The listeners
 * are called in the order they were added; a listener added or removed while they are called takes part from the next call on.
 * <p>
 * An issuer without a player (an observer or a replay viewer) issues nothing and takes no input. The issuer reads its player at each use, fixed or
 * from a supplier ({@link #ofPlayerSupplier}); a pending action stays pending when the player changes and is issued for the player of that time.
 * <p>
 * The picker reads the event's position, so it takes the coordinates of the events the issuer receives ({@link InputEvent#createAt}).
 */
public class StandardCommandIssuer implements CommandIssuer {
    /**
     * The modifiers the key bindings of an issuer compare: Control, Alt and Super, not Shift.
     */
    public static final int COMPARED_MODIFIERS = KeyModifier.CONTROL.getMask() | KeyModifier.ALT.getMask() | KeyModifier.SUPER.getMask();

    /**
     * Creates a {@link StandardCommandIssuer} instance whose player a supplier gives at each use, without a default action.
     *
     * @param playerSupplier the supplier of the local player who issues the commands, giving {@code null} for an observer
     * @param sink           the receiver of the commands, or {@code null} for an observer
     * @param selection      the player's selection
     * @param bindings       the key bindings of the actions
     * @param picker         the finder of the target the player points at
     * @param targeting      the targeting mode that holds the pending action
     * @return the created {@link StandardCommandIssuer} instance
     */
    public static @NotNull StandardCommandIssuer ofPlayerSupplier(@NotNull Supplier<@Nullable Player> playerSupplier,
                                                                  @Nullable CommandSink sink,
                                                                  @NotNull Selection selection,
                                                                  @NotNull KeyBindingTable<CommandAction> bindings,
                                                                  @NotNull TargetPicker picker,
                                                                  @NotNull TargetingMode targeting) {
        return new StandardCommandIssuer(playerSupplier, sink, selection, bindings, picker, targeting);
    }


    private final @NotNull Supplier<@Nullable Player> playerSupplier;
    private final @Nullable CommandSink sink;
    private final @NotNull Selection selection;

    private final @NotNull KeyBindingTable<CommandAction> bindings;
    private final @NotNull TargetPicker picker;
    private final @NotNull TargetingMode targeting;

    private @Nullable CommandAction defaultAction;

    private final @NotNull List<@NotNull Listener> listeners;

    /**
     * Creates a {@link StandardCommandIssuer} instance without a default action and with its own targeting mode.
     *
     * @param player    the local player who issues the commands, or {@code null} for an observer
     * @param sink      the receiver of the commands, or {@code null} for an observer
     * @param selection the player's selection
     * @param bindings  the key bindings of the actions
     * @param picker    the finder of the target the player points at
     */
    public StandardCommandIssuer(@Nullable Player player,
                                 @Nullable CommandSink sink,
                                 @NotNull Selection selection,
                                 @NotNull KeyBindingTable<CommandAction> bindings,
                                 @NotNull TargetPicker picker) {
        this(player, sink, selection, bindings, picker, new TargetingMode());
    }

    /**
     * Creates a {@link StandardCommandIssuer} instance without a default action.
     *
     * @param player    the local player who issues the commands, or {@code null} for an observer
     * @param sink      the receiver of the commands, or {@code null} for an observer
     * @param selection the player's selection
     * @param bindings  the key bindings of the actions
     * @param picker    the finder of the target the player points at
     * @param targeting the targeting mode that holds the pending action
     */
    public StandardCommandIssuer(@Nullable Player player,
                                 @Nullable CommandSink sink,
                                 @NotNull Selection selection,
                                 @NotNull KeyBindingTable<CommandAction> bindings,
                                 @NotNull TargetPicker picker,
                                 @NotNull TargetingMode targeting) {
        this(() -> player, sink, selection, bindings, picker, targeting);
    }

    /**
     * Creates a {@link StandardCommandIssuer} instance whose player a supplier gives at each use, without a default action.
     *
     * @param playerSupplier the supplier of the local player who issues the commands, giving {@code null} for an observer
     * @param sink           the receiver of the commands, or {@code null} for an observer
     * @param selection      the player's selection
     * @param bindings       the key bindings of the actions
     * @param picker         the finder of the target the player points at
     * @param targeting      the targeting mode that holds the pending action
     */
    private StandardCommandIssuer(@NotNull Supplier<@Nullable Player> playerSupplier,
                                  @Nullable CommandSink sink,
                                  @NotNull Selection selection,
                                  @NotNull KeyBindingTable<CommandAction> bindings,
                                  @NotNull TargetPicker picker,
                                  @NotNull TargetingMode targeting) {
        this.playerSupplier = playerSupplier;
        this.sink           = sink;
        this.selection      = selection;

        this.bindings  = bindings;
        this.picker    = picker;
        this.targeting = targeting;

        this.defaultAction = null;

        this.listeners = new CopyOnWriteArrayList<>();
    }

    /**
     * @return the local player who issues the commands, or {@code null} for an observer
     */
    @Override
    public @Nullable Player findPlayer() {
        return this.playerSupplier.get();
    }

    /**
     * @return the player's selection
     */
    @Override
    public @NotNull Selection getSelection() {
        return this.selection;
    }

    /**
     * @return the key bindings of the actions
     */
    @Override
    public @NotNull KeyBindingTable<CommandAction> getBindings() {
        return this.bindings;
    }

    /**
     * @return the targeting mode that holds the pending action
     */
    public @NotNull TargetingMode getTargeting() {
        return this.targeting;
    }

    /**
     * @return the action of a right press on the map, or {@code null} if a right press issues nothing
     */
    @Override
    public @Nullable CommandAction findDefaultAction() {
        return this.defaultAction;
    }

    /**
     * Sets the action of a right press on the map.
     *
     * @param defaultAction the action, or {@code null} if a right press issues nothing
     */
    @Override
    public void setDefaultAction(@Nullable CommandAction defaultAction) {
        this.defaultAction = defaultAction;
    }

    /**
     * @return the targeted action waiting for its target, or {@code null} if none
     */
    @Override
    public @Nullable CommandAction findPendingAction() {
        return this.targeting.findAction();
    }


    /**
     * Adds a listener of the submitted commands and the refused actions, called after the listeners added before it.
     *
     * @param listener the listener
     */
    @Override
    public void addListener(@NotNull Listener listener) {
        this.listeners.add(listener);
    }

    /**
     * Removes a listener of the submitted commands and the refused actions.
     *
     * @param listener the listener
     * @return {@code true} if the issuer held the listener, {@code false} otherwise
     */
    @Override
    public boolean removeListener(@NotNull Listener listener) {
        return this.listeners.remove(listener);
    }


    /**
     * Submits one command of the local player to the command receiver and tells the listeners. An issuer without a player submits nothing.
     *
     * @param <C>     the command class
     * @param type    the command type
     * @param command the command
     */
    @Override
    public <C> void submit(@NotNull CommandType<C> type, @NotNull C command) {
        Player current = this.findPlayer();
        CommandSink currentSink = this.sink;

        if (current == null || currentSink == null) {
            return;
        }

        currentSink.submit(current, type, command);

        for (Listener listener : this.listeners) {
            listener.onCommandSubmitted(type, command);
        }
    }

    /**
     * Runs an action for the selected units. An action without a target issues its commands at once and a targeted one becomes the pending
     * action; a refused action does neither and its verdict goes to the listeners.
     *
     * @param action the action
     * @param queued whether the commands queue after the units' current orders
     * @return {@code true} if the action ran, waits for its target or was refused, {@code false} if the selection is empty or the issuer has no player
     */
    @Override
    public boolean run(@NotNull CommandAction action, boolean queued) {
        if (this.findPlayer() == null || this.selection.isEmpty()) {
            return false;
        }

        if (this.refuse(action)) {
            return true;
        }

        if (action.isTargeted()) {
            this.targeting.start(action);
        } else {
            action.issue(this, null, queued);
        }

        return true;
    }

    /**
     * Drops the pending action.
     *
     * @return {@code true} if an action was pending, {@code false} otherwise
     */
    @Override
    public boolean cancel() {
        return this.targeting.cancel();
    }

    /**
     * Handles an input event: a bound key runs its action, Escape or a right press cancels the pending action, a left press on the map issues
     * the pending action and a right press on the map issues the default action.
     *
     * @param event the event
     * @return {@code true} if the event ran, issued or cancelled an action or a pending action refused the target, {@code false} otherwise
     */
    @Override
    public boolean handleInput(@NotNull InputEvent event) {
        if (this.findPlayer() == null) {
            return false;
        }

        boolean queued = event.isModifierDown(KeyModifier.SHIFT);

        if (event.isKeyDown()) {
            if (event.getKey() == Key.ESCAPE && this.cancel()) {
                return true;
            }

            KeyBinding<CommandAction> binding = this.bindings.find(event);

            return binding != null && this.run(binding.getAction(), queued);
        }

        if (event.getType() != InputEvent.Type.BUTTON_PRESSED) {
            return false;
        }

        CommandAction pending = this.targeting.findAction();

        if (event.findButton() == PointerButton.RIGHT && pending != null) {
            return this.cancel();
        }

        CommandAction action = event.findButton() == PointerButton.LEFT ? pending
                                                                        : event.findButton() == PointerButton.RIGHT ? this.defaultAction : null;

        if (action == null || pending == null && this.selection.isEmpty()) {
            return false;
        }

        CommandTarget target = this.picker.pick(event.getX(), event.getY());

        if (target == null) {
            return false;
        }

        if (action == pending && this.refuse(action)) {
            this.targeting.cancel();

            return true;
        }

        // The pending action stays pending while it is issued and keeps waiting if it refuses the target.
        if (action.issue(this, target, queued) && this.targeting.findAction() == action) {
            this.targeting.cancel();
        }

        return true;
    }

    /**
     * Saves the current values, between two ticks.
     * <p>
     * Saves the pending action ({@link TargetingMode}).
     *
     * @return the saved values
     */
    @Override
    public StatePart.@NotNull SavedValues saveValues() {
        return this.targeting.saveValues();
    }

    /**
     * Checks whether an action is refused and hands its verdict to the listeners.
     *
     * @param action the action
     * @return {@code true} if the action is refused, {@code false} otherwise
     */
    private boolean refuse(@NotNull CommandAction action) {
        ActionVerdict refusal = action.findRefusal(this);

        if (refusal == null) {
            return false;
        }

        for (Listener listener : this.listeners) {
            listener.onCommandRefused(refusal);
        }

        return true;
    }
}
