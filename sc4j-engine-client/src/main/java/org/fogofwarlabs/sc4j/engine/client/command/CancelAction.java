package org.fogofwarlabs.sc4j.engine.client.command;

import org.fogofwarlabs.sc4j.engine.action.PlayerActions;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.UnitLifecycleState;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.production.CancelProductionCommandType;
import org.fogofwarlabs.sc4j.engine.production.CancelResearchCommandType;
import org.fogofwarlabs.sc4j.engine.production.ProductionSystem;
import org.fogofwarlabs.sc4j.engine.production.QueueEntry;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Cancels, for the first selected unit of the local player whose cancel the game's rules allow ({@link #canCancel}), its construction, else the
 * last entry of its production queue, else its research. The action has no target.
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
     * @return {@code true} if the action needs a target the player points at, {@code false} if it runs at once
     */
    @Override
    public boolean isTargeted() {
        return false;
    }

    /**
     * Checks whether the game's rules let a player cancel the construction of a building under construction
     * ({@link PlayerActions#cancelConstruction}) or the last queue entry of another unit ({@link PlayerActions#cancelTraining}), else its research
     * ({@link PlayerActions#cancelResearch}). Research counts only when the action has a research cancel command.
     *
     * @param player the player
     * @param unit   the unit
     * @return {@code true} if the unit belongs to the player and its construction, its queue's last entry or its research may be cancelled, {@code false} otherwise
     */
    public boolean canCancel(@NotNull Player player, @NotNull Unit unit) {
        if (unit.findOwner() != player) {
            return false;
        }

        if (unit.getLifecycleState() == UnitLifecycleState.UNDER_CONSTRUCTION) {
            return this.actions.cancelConstruction(this.commandRequest.getPreview(player), unit).isAllowed();
        }

        QueueEntry entry = this.findCancelledEntry(unit);

        if (entry != null) {
            return this.actions.cancelTraining(this.commandRequest.getPreview(player), entry).isAllowed();
        }

        CommandRequest researchRequest = this.researchCommandRequest;

        return researchRequest != null && this.actions.cancelResearch(researchRequest.getPreview(player), unit).isAllowed();
    }

    /**
     * Finds the queue entry the action cancels at a unit that is not under construction: the last entry of its queue.
     *
     * @param unit the unit
     * @return the entry, or {@code null} if the queue is empty
     */
    private @Nullable QueueEntry findCancelledEntry(@NotNull Unit unit) {
        List<QueueEntry> entries = this.production.getQueueEntries(unit);

        return entries.isEmpty() ? null : entries.getLast();
    }


    /**
     * Submits the action's commands. A targeted action stays the pending action of the issuer's {@link TargetingMode} while it is issued; if it
     * refuses the target, it keeps waiting for another.
     * <p>
     * Cancels, for the first selected unit of the local player whose cancel the game's rules allow ({@link #canCancel}), its construction, else
     * its queue's last entry, else its research.
     *
     * @param issuer the issuer with the local player, the selection and the command sink
     * @param target the target the player pointed at, or {@code null} for an action without a target
     * @param queued whether the commands queue after the units' current orders
     * @return {@code true} if a cancel was submitted, {@code false} if no selected unit has something the player may cancel
     */
    @Override
    public boolean issue(@NotNull CommandIssuer issuer, @Nullable CommandTarget target, boolean queued) {
        Player player = issuer.requirePlayer();

        for (Unit unit : issuer.getSelection().getUnits()) {
            if (!this.canCancel(player, unit)) {
                continue;
            }

            if (unit.getLifecycleState() == UnitLifecycleState.UNDER_CONSTRUCTION) {
                this.cancelConstruction(issuer, unit);

                return true;
            }

            QueueEntry entry = this.findCancelledEntry(unit);

            if (entry != null) {
                this.cancelEntry(issuer, entry);
            } else {
                this.cancelResearch(issuer, unit);
            }

            return true;
        }

        return false;
    }

    /**
     * Cancels the construction of a building under construction.
     *
     * @param issuer   the issuer with the local player and the command sink
     * @param building the building under construction
     */
    public void cancelConstruction(@NotNull CommandIssuer issuer, @NotNull Unit building) {
        issuer.submit(this.commandType, this.commandType.create(this.game, building));
    }

    /**
     * Cancels an entry of a producer's queue.
     *
     * @param issuer the issuer with the local player and the command sink
     * @param entry  the entry, read from the game's production system
     */
    public void cancelEntry(@NotNull CommandIssuer issuer, @NotNull QueueEntry entry) {
        issuer.submit(this.commandType, this.commandType.create(this.game, entry));
    }

    /**
     * Cancels the research of a producer. Does nothing if the action has no research cancel command.
     *
     * @param issuer   the issuer with the local player and the command sink
     * @param producer the producer
     */
    public void cancelResearch(@NotNull CommandIssuer issuer, @NotNull Unit producer) {
        CancelResearchCommandType researchCancel = this.researchCommandType;

        if (researchCancel != null) {
            issuer.submit(researchCancel, researchCancel.create(this.game, producer));
        }
    }
}
