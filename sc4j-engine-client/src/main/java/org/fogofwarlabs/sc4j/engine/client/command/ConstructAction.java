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
import org.fogofwarlabs.sc4j.engine.production.ConstructBuildingCommandType;
import org.fogofwarlabs.sc4j.engine.production.ConstructionSystem;
import org.fogofwarlabs.sc4j.engine.production.ProductionSystem;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Constructs a building with a selected worker: a targeted action whose target is the building's site, which submits one
 * {@link ConstructBuildingCommandType} command for the first selected unit of the local player the game's rules let construct the type now
 * ({@link PlayerActions#checkConstruction}). It refuses a site the order would be refused at: the preview of the build action the command
 * executes ({@link PlayerActions#build}), which checks the site when the construction system checks it as the order is given
 * ({@link ConstructionSystem#isSiteCheckedOnOrder()}); otherwise the game checks the site when the worker places the building. While the action
 * waits for its site, the game screen shows the building's footprint by the game's placement rules. The action is refused ({@link #findRefusal})
 * while no selected unit may construct the type, with the verdict of the first selected unit that could construct it later, else of the first
 * selected unit of the player.
 */
public final class ConstructAction implements CommandAction {
    private final @NotNull Game game;

    private final @NotNull ConstructBuildingCommandType commandType;
    private final @NotNull UnitType buildingType;

    private final @NotNull PlayerActions actions;
    private final @NotNull ConstructionSystem construction;
    private final @NotNull ProductionSystem production;

    private final @NotNull CommandRequest commandRequest;
    private final @NotNull ActorCheckUtils.ActorCheck check;

    /**
     * Creates a {@link ConstructAction} instance.
     *
     * @param game         the game the selected units belong to
     * @param commandType  the construction command of the mod's command stream
     * @param buildingType the building type to construct
     */
    public ConstructAction(@NotNull Game game, @NotNull ConstructBuildingCommandType commandType, @NotNull UnitType buildingType) {
        this.game = game;

        this.commandType  = commandType;
        this.buildingType = buildingType;

        this.actions      = game.getPlayerActions();
        this.construction = game.getSystem(ConstructionSystem.KEY);
        this.production   = game.getSystem(ProductionSystem.KEY);

        this.commandRequest = new CommandRequest(commandType);
        this.check          = this::checkConstruction;
    }

    /**
     * @return the building type to construct
     */
    public @NotNull UnitType getBuildingType() {
        return this.buildingType;
    }

    /**
     * @return {@code true} if the action needs a target the player points at, {@code false} if it runs at once: construction waits for its site
     */
    @Override
    public boolean isTargeted() {
        return true;
    }

    /**
     * Finds the building whose site the action waits for, so that the screen shows its footprint under the pointer while the action waits.
     *
     * @return the building type to construct
     */
    @Override
    public @NotNull UnitType findPlacementType() {
        return this.buildingType;
    }

    /**
     * Finds the unit that would place the building whose site the action waits for, so that the screen checks the site with it as the builder
     * and shows the footprint that comes with the site.
     *
     * @param issuer the issuer: the local player and the selection
     * @return the first selected unit of the local player that may construct the type now, or {@code null} if there is none
     */
    @Override
    public @Nullable Unit findPlacementBuilder(@NotNull CommandIssuer issuer) {
        return ActorCheckUtils.findActor(issuer, this.check);
    }

    /**
     * Returns the resources the action spends.
     *
     * @return the cost of the building type in the game's construction system
     */
    @Override
    public @NotNull ResourceCost getCost() {
        return this.construction.getCost(this.buildingType);
    }

    /**
     * Returns the capacity of each kind the action's unit uses.
     *
     * @return the capacity amounts of the building type in the game's production system
     */
    @Override
    public @NotNull TypeAmounts<CapacityKind> getCapacityCost() {
        return this.production.getCapacityCost(this.buildingType);
    }


    /**
     * Submits the action's commands. A targeted action is still the waiting action of the issuer's {@link TargetingMode} while it is
     * issued; it may refuse the target (for example a place a building cannot stand on), and then it keeps waiting for another.
     * <p>
     * Submits one construction command at the target's position for the first selected unit of the local player that may construct the type
     * now, if the preview of the build action the command executes allows it ({@link PlayerActions#build}).
     *
     * @param issuer the issuer: the local player, the selection and the command sink
     * @param target the target the player pointed at, or {@code null} for an action without a target
     * @param queued whether the commands queue after the units' current orders (Shift held)
     * @return {@code true} if the action took the target, {@code false} if it refused it: here without target, without a unit that may construct the type or at a site the order would be refused at
     */
    @Override
    public boolean issue(@NotNull CommandIssuer issuer, @Nullable CommandTarget target, boolean queued) {
        Unit worker = ActorCheckUtils.findActor(issuer, this.check);

        if (target == null || worker == null) {
            return false;
        }

        int x = target.getX();
        int y = target.getY();

        if (!this.actions.build(this.commandRequest.getPreview(issuer.requirePlayer()), worker, this.buildingType, x, y).isAllowed()) {
            return false;
        }

        issuer.submit(this.commandType, this.commandType.create(this.game, worker, this.buildingType, x, y));

        return true;
    }

    /**
     * Finds why the action cannot run now for the issuer's player and selection, for example a missing requirement or resource: the verdict
     * of the game's rules.
     * <p>
     * Without a selected unit that may construct the type now, the verdict of the first selected unit of the player that could construct it
     * later, else of the first selected unit of the player.
     *
     * @param issuer the issuer: the local player and the selection
     * @return the refused verdict, or {@code null} if the action may run
     */
    @Override
    public @Nullable ActionVerdict findRefusal(@NotNull CommandIssuer issuer) {
        return ActorCheckUtils.findRefusal(issuer, this.check);
    }

    /**
     * Checks whether the game's rules let a player construct the type with a unit now, without a site.
     *
     * @param player the player
     * @param unit   the unit
     * @return the verdict
     */
    private @NotNull ActionVerdict checkConstruction(@NotNull Player player, @NotNull Unit unit) {
        return this.actions.checkConstruction(this.commandRequest.getPreview(player), unit, this.buildingType);
    }
}
