package org.fogofwarlabs.sc4j.engine.client.command;

import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.client.input.*;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Translates the local player's input into commands for the selected units, the engine default {@link CommandIssuer}:
 * <ul>
 * <li>a key press (or a repeat of a repeatable binding) of a bound key runs its {@link CommandAction} ({@link #run}); a targeted action waits
 * for a target as the pending action of the {@link TargetingMode};</li>
 * <li>with a pending action, a left press on the map ({@link TargetPicker}) issues it at the target (an action that refuses the target keeps
 * waiting), a right press or Escape cancels it;</li>
 * <li>without a pending action, a right press on the map issues the default action (for example move or attack) at the target.</li>
 * </ul>
 * Shift held queues the commands after the units' current orders, so a binding table that leaves Shift out of its compared modifiers
 * ({@link #COMPARED_MODIFIERS}) runs a bound action queued with Shift. The commands go to the {@link CommandSink} in the order they are issued;
 * no action runs and no default action is issued while the selection is empty. An action the player cannot run now
 * ({@link CommandAction#findRefusal}) neither runs nor waits, and a pending action that became refused is dropped when it would be issued;
 * each refused verdict of the game's rules goes to the refusal listener ({@link #setRefusalListener}). A pending action started with a selection
 * is issued even if the selection emptied meanwhile: the action decides what it submits.
 * <p>
 * An issuer without player (an observer or a replay viewer) issues nothing: it runs no action and takes no input. The issuer reads its player at
 * each use, a fixed player or the one a supplier gives ({@link #ofPlayerSupplier}), so a client whose issuing player changes while the screen
 * runs (a replay viewer who switches the shown player) keeps one issuer; a pending action stays pending across the change and is issued for the
 * player of that time.
 * <p>
 * The picker reads the event's position: a client that hands the issuer events in its own coordinates (for example map pixels,
 * {@link InputEvent#createAt}) gives it a picker of those coordinates.
 */
public final class StandardCommandIssuer implements CommandIssuer {
    /**
     * The modifiers the key bindings of an issuer compare: Control, Alt and Super, not Shift, which queues the action of a binding.
     */
    public static final int COMPARED_MODIFIERS = KeyModifier.CONTROL.getMask() | KeyModifier.ALT.getMask() | KeyModifier.SUPER.getMask();

    /**
     * Creates a {@link StandardCommandIssuer} instance whose player a supplier gives at each use, without a default action.
     *
     * @param playerSupplier the supplier of the local player who issues the commands, which gives {@code null} while an observer issues none
     * @param sink           the receiver of the commands, or {@code null} for an observer
     * @param selection      the player's selection
     * @param bindings       the key bindings of the actions
     * @param picker         the finder of the target the player points at
     * @param targeting      the targeting mode, shared with the interface that shows it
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

    private @Nullable Consumer<@NotNull ActionVerdict> refusalListener;

    /**
     * Creates a {@link StandardCommandIssuer} instance without a default action and with its own targeting mode.
     *
     * @param player    the local player who issues the commands, or {@code null} for an observer who issues none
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
     * @param player    the local player who issues the commands, or {@code null} for an observer who issues none
     * @param sink      the receiver of the commands, or {@code null} for an observer
     * @param selection the player's selection
     * @param bindings  the key bindings of the actions
     * @param picker    the finder of the target the player points at
     * @param targeting the targeting mode, shared with the interface that shows it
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
     * @param playerSupplier the supplier of the local player who issues the commands, which gives {@code null} while an observer issues none
     * @param sink           the receiver of the commands, or {@code null} for an observer
     * @param selection      the player's selection
     * @param bindings       the key bindings of the actions
     * @param picker         the finder of the target the player points at
     * @param targeting      the targeting mode, shared with the interface that shows it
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

        this.refusalListener = null;
    }

    /**
     * @return the local player who issues the commands, or {@code null} for an observer
     */
    @Override
    public @Nullable Player getPlayer() {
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
    public @Nullable CommandAction getDefaultAction() {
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
     * @return the receiver of the refusals of the actions the player tries to run, or {@code null} for none
     */
    @Override
    public @Nullable Consumer<@NotNull ActionVerdict> getRefusalListener() {
        return this.refusalListener;
    }

    /**
     * Sets the receiver of the refusals of the actions the player tries to run, for example to show a message.
     *
     * @param refusalListener the receiver, or {@code null} for none
     */
    @Override
    public void setRefusalListener(@Nullable Consumer<@NotNull ActionVerdict> refusalListener) {
        this.refusalListener = refusalListener;
    }

    /**
     * @return the targeted action waiting for its target, or {@code null}
     */
    @Override
    public @Nullable CommandAction getPendingAction() {
        return this.targeting.getAction();
    }


    /**
     * Submits one command of the local player to the receiver of the commands; an observer's issuer submits nothing.
     *
     * @param <C>     the command class
     * @param type    the command type
     * @param command the command
     */
    @Override
    public <C> void submit(@NotNull CommandType<C> type, @NotNull C command) {
        Player current = this.getPlayer();
        CommandSink currentSink = this.sink;

        if (current != null && currentSink != null) {
            currentSink.submit(current, type, command);
        }
    }

    /**
     * Runs an action for the selected units: an action without a target issues its commands now, a targeted one becomes the pending action;
     * an action the player cannot run now does neither, and its refused verdict goes to the refusal listener. A key binding or a command card
     * button calls it.
     *
     * @param action the action
     * @param queued whether the commands queue after the units' current orders
     * @return {@code true} if the action ran, waits for its target or was refused, {@code false} if the selection is empty or the issuer has no player
     */
    @Override
    public boolean run(@NotNull CommandAction action, boolean queued) {
        if (this.getPlayer() == null || this.selection.isEmpty()) {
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
     * the pending action and a right press on the map the default action.
     *
     * @param event the event
     * @return {@code true} if the event ran, issued or cancelled an action or a pending action refused the target, {@code false} otherwise
     */
    @Override
    public boolean handleInput(@NotNull InputEvent event) {
        if (this.getPlayer() == null) {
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

        CommandAction pending = this.targeting.getAction();

        if (event.getButton() == PointerButton.RIGHT && pending != null) {
            return this.cancel();
        }

        CommandAction action = event.getButton() == PointerButton.LEFT ? pending
                                                                       : event.getButton() == PointerButton.RIGHT ? this.defaultAction : null;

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

        // The pending action stays pending while it is issued (it may read it) and keeps waiting if it refuses the target.
        if (action.issue(this, target, queued) && this.targeting.getAction() == action) {
            this.targeting.cancel();
        }

        return true;
    }

    /**
     * Checks whether an action is refused now and hands its refused verdict to the refusal listener.
     *
     * @param action the action
     * @return {@code true} if the action is refused, {@code false} otherwise
     */
    private boolean refuse(@NotNull CommandAction action) {
        ActionVerdict refusal = action.findRefusal(this);

        if (refusal == null) {
            return false;
        }

        Consumer<ActionVerdict> listener = this.refusalListener;

        if (listener != null) {
            listener.accept(refusal);
        }

        return true;
    }
}
