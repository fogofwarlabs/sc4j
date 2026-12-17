package org.fogofwarlabs.sc4j.engine.client.command;

import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.action.PlayerActions;
import org.fogofwarlabs.sc4j.engine.content.economy.ResourceCost;
import org.fogofwarlabs.sc4j.engine.content.economy.TypeAmounts;
import org.fogofwarlabs.sc4j.engine.content.type.CapacityKind;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.production.ProductionSystem;
import org.fogofwarlabs.sc4j.engine.production.TrainUnitCommandType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Trains a unit type at a selected producer. The action has no target and submits one {@link TrainUnitCommandType} command for the first
 * selected unit of the local player the game's rules let train the type ({@link PlayerActions#checkTraining}). The game checks the command again
 * when it runs.
 */
public final class TrainAction implements CommandAction {
    private final @NotNull Game game;

    private final @NotNull TrainUnitCommandType commandType;
    private final @NotNull UnitType unitType;

    private final @NotNull PlayerActions actions;
    private final @NotNull ProductionSystem production;

    private final @NotNull CommandRequest commandRequest;
    private final @NotNull ActorCheckUtils.ActorCheck check;

    /**
     * Creates a {@link TrainAction} instance.
     *
     * @param game        the game the selected units belong to
     * @param commandType the training command of the mod's command stream
     * @param unitType    the unit type to train
     */
    public TrainAction(@NotNull Game game, @NotNull TrainUnitCommandType commandType, @NotNull UnitType unitType) {
        this.game = game;

        this.commandType = commandType;
        this.unitType    = unitType;

        this.actions    = game.getPlayerActions();
        this.production = game.getSystem(ProductionSystem.KEY);

        this.commandRequest = new CommandRequest(commandType);
        this.check          = this::checkTraining;
    }

    /**
     * @return the unit type to train
     */
    public @NotNull UnitType getUnitType() {
        return this.unitType;
    }

    /**
     * @return {@code true} if the action needs a target the player points at, {@code false} if it runs at once
     */
    @Override
    public boolean isTargeted() {
        return false;
    }

    /**
     * Returns the resources the action spends.
     *
     * @return the cost of the unit type in the production system
     */
    @Override
    public @NotNull ResourceCost getCost() {
        return this.production.getCost(this.unitType);
    }

    /**
     * Returns the capacity of each kind the action's unit uses.
     *
     * @return the capacity amounts of the unit type in the production system
     */
    @Override
    public @NotNull TypeAmounts<CapacityKind> getCapacityCost() {
        return this.production.getCapacityCost(this.unitType);
    }


    /**
     * Submits the action's commands. A targeted action stays the pending action of the issuer's {@link TargetingMode} while it is issued; if it
     * refuses the target, it keeps waiting for another.
     * <p>
     * Submits one training command for the first selected unit of the local player that may train the type; training always joins the
     * producer's queue.
     *
     * @param issuer the issuer with the local player, the selection and the command sink
     * @param target the target the player pointed at, or {@code null} for an action without a target
     * @param queued whether the commands queue after the units' current orders
     * @return {@code true} if the action ran, {@code false} if no selected unit may train the type
     */
    @Override
    public boolean issue(@NotNull CommandIssuer issuer, @Nullable CommandTarget target, boolean queued) {
        Unit producer = ActorCheckUtils.findActor(issuer, this.check);

        if (producer == null) {
            return false;
        }

        issuer.submit(this.commandType, this.commandType.create(this.game, producer, this.unitType));

        return true;
    }

    /**
     * Finds why the action cannot run for the issuer's player and selection.
     * <p>
     * Returns the verdict of the first selected unit of the player that may train the type later, else that of the first selected unit of the
     * player.
     *
     * @param issuer the issuer with the local player and the selection
     * @return the refused verdict, or {@code null} if the action may run
     */
    @Override
    public @Nullable ActionVerdict findRefusal(@NotNull CommandIssuer issuer) {
        return ActorCheckUtils.findRefusal(issuer, this.check);
    }

    /**
     * Finds why the result of the action, which may run, will wait, for example a queued unit without the capacity it needs.
     * <p>
     * Returns the wait verdict of the producer the action trains at ({@link ProductionSystem#checkWaiting}).
     *
     * @param issuer the issuer with the local player and the selection
     * @return the verdict of the wait, or {@code null} if the result will not wait
     */
    @Override
    public @Nullable ActionVerdict findWarning(@NotNull CommandIssuer issuer) {
        Unit producer = ActorCheckUtils.findActor(issuer, this.check);
        ActionVerdict verdict = producer != null ? this.production.checkWaiting(producer, this.unitType) : null;

        return verdict != null && !verdict.isAllowed() ? verdict : null;
    }

    /**
     * Checks whether the game's rules let a player train the type at a unit.
     *
     * @param player the player
     * @param unit   the unit
     * @return the verdict
     */
    private @NotNull ActionVerdict checkTraining(@NotNull Player player, @NotNull Unit unit) {
        return this.actions.checkTraining(this.commandRequest.getPreview(player), unit, this.unitType);
    }
}
