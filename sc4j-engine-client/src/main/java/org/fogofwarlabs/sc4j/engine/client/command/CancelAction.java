package org.fogofwarlabs.sc4j.engine.client.command;

import org.fogofwarlabs.sc4j.engine.action.PlayerActions;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.UnitLifecycleState;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.production.CancelProductionCommandType;
import org.fogofwarlabs.sc4j.engine.production.CancelResearchCommandType;
import org.fogofwarlabs.sc4j.engine.production.ProductionSystem;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Cancels what a selected unit makes: an action without a target that cancels, for the first selected unit of the local player whose cancel the
 * game's rules allow now ({@link #canCancel}), its construction, else the last entry of its production queue, else its research. The game refunds
 * by its rules. The queue panel cancels a chosen slot through the same action ({@link #cancelSlot}).
 */
public final class CancelAction implements CommandAction {
    private final @NotNull Game game;

    private final @NotNull CancelProductionCommandType commandType;
    private final @Nullable CancelResearchCommandType researchCommandType;

    private final @NotNull PlayerActions actions;
    private final @NotNull ProductionSystem production;

    private final @NotNull CommandRequest commandRequest;
    private final @Nullable CommandRequest researchCommandRequest;

    /**
     * Creates a {@link CancelAction} instance.
     *
     * @param game                the game the selected units belong to
     * @param commandType         the cancel command of the mod's command stream (construction and queue slots)
     * @param researchCommandType the research cancel command of the mod's command stream, or {@code null} if research is not cancelled
     */
    public CancelAction(@NotNull Game game, @NotNull CancelProductionCommandType commandType, @Nullable CancelResearchCommandType researchCommandType) {
        this.game = game;

        this.commandType         = commandType;
        this.researchCommandType = researchCommandType;

        this.actions    = game.getPlayerActions();
        this.production = game.getSystem(ProductionSystem.KEY);

        this.commandRequest         = new CommandRequest(commandType);
        this.researchCommandRequest = researchCommandType != null ? new CommandRequest(researchCommandType) : null;
    }

    /**
     * @return {@code true} if the action needs a target the player points at, {@code false} if it runs at once: cancelling runs at once
     */
    @Override
    public boolean isTargeted() {
        return false;
    }

    /**
     * Checks whether the game's rules let a player cancel what a unit makes now, with the preview of the request of the command the action
     * submits: the cancel of the player actions ({@link PlayerActions#cancel}) for the construction of a building under construction or the last
     * entry of a queue, else the research cancel ({@link PlayerActions#cancelResearch}) while the action has a research cancel command.
     *
     * @param player the player
     * @param unit   the unit
     * @return {@code true} if the unit belongs to the player and its construction, its queue's last entry or its research may be cancelled now, {@code false} otherwise
     */
    public boolean canCancel(@NotNull Player player, @NotNull Unit unit) {
        if (unit.getOwner() != player) {
            return false;
        }

        int slot = this.findCancelledSlot(unit);

        if (slot >= 0) {
            return this.actions.cancel(this.commandRequest.getPreview(player), unit, slot).isAllowed();
        }

        CommandRequest researchRequest = this.researchCommandRequest;

        return researchRequest != null && this.actions.cancelResearch(researchRequest.getPreview(player), unit).isAllowed();
    }

    /**
     * Returns the slot the action cancels at a unit: slot {@code 0} of a building under construction, its construction, else the last entry of
     * its queue.
     *
     * @param unit the unit
     * @return the slot, or {@code -1} for a unit that is not under construction and whose queue is empty
     */
    private int findCancelledSlot(@NotNull Unit unit) {
        return unit.getLifecycleState() == UnitLifecycleState.UNDER_CONSTRUCTION ? 0 : this.production.getQueueLength(unit) - 1;
    }


    /**
     * Submits the action's commands. A targeted action is still the waiting action of the issuer's {@link TargetingMode} while it is
     * issued; it may refuse the target (for example a place a building cannot stand on), and then it keeps waiting for another.
     * <p>
     * Cancels, for the first selected unit of the local player whose cancel the game's rules allow now ({@link #canCancel}), its construction,
     * else its queue's last entry, else its research.
     *
     * @param issuer the issuer: the local player, the selection and the command sink
     * @param target the target the player pointed at, or {@code null} for an action without a target
     * @param queued whether the commands queue after the units' current orders (Shift held)
     * @return {@code true} if a cancel was submitted, {@code false} if no selected unit has something the game's rules let the player cancel now
     */
    @Override
    public boolean issue(@NotNull CommandIssuer issuer, @Nullable CommandTarget target, boolean queued) {
        Player player = issuer.requirePlayer();

        for (Unit unit : issuer.getSelection().getUnits()) {
            if (!this.canCancel(player, unit)) {
                continue;
            }

            int slot = this.findCancelledSlot(unit);

            if (slot >= 0) {
                this.cancelSlot(issuer, unit, slot);
            } else {
                this.cancelResearch(issuer, unit);
            }

            return true;
        }

        return false;
    }

    /**
     * Cancels one slot of a producer: a queue entry, or slot {@code 0} of a building under construction, its construction.
     *
     * @param issuer   the issuer: the local player and the command sink
     * @param producer the producer
     * @param slot     the queue slot
     */
    public void cancelSlot(@NotNull CommandIssuer issuer, @NotNull Unit producer, int slot) {
        issuer.submit(this.commandType, this.commandType.create(this.game, producer, slot));
    }

    /**
     * Cancels the research of a producer, when the action has a research cancel command.
     *
     * @param issuer   the issuer: the local player and the command sink
     * @param producer the producer
     */
    public void cancelResearch(@NotNull CommandIssuer issuer, @NotNull Unit producer) {
        CancelResearchCommandType researchCancel = this.researchCommandType;

        if (researchCancel != null) {
            issuer.submit(researchCancel, researchCancel.create(this.game, producer));
        }
    }
}
