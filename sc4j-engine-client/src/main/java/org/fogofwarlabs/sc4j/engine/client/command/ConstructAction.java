package org.fogofwarlabs.sc4j.engine.client.command;

import org.fogofwarlabs.sc4j.engine.action.ActionRequest;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.action.PlayerActions;
import org.fogofwarlabs.sc4j.engine.content.economy.ResourceCost;
import org.fogofwarlabs.sc4j.engine.content.economy.TypeAmounts;
import org.fogofwarlabs.sc4j.engine.content.type.CapacityKind;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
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
 * Constructs a building with a selected worker. The action targets the building's site and submits one {@link ConstructBuildingCommandType}
 * command for the first selected unit of the local player the game's rules let construct the type ({@link PlayerActions#checkConstruction}).
 * <p>
 * It refuses a site the preview of the build action refuses ({@link PlayerActions#build(ActionRequest, Unit, UnitType, int, int, OrderType,
 * boolean)}), which checks the site ({@link ConstructionSystem#checkConstruction(Unit, UnitType, int, int)}). A queued construction is appended
 * after the worker's orders.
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
     * @return {@code true} if the action needs a target the player points at, {@code false} if it runs at once
     */
    @Override
    public boolean isTargeted() {
        return true;
    }

    /**
     * Finds the building type the action places at its target.
     *
     * @return the building type to construct
     */
    @Override
    public @NotNull UnitType findPlacementType() {
        return this.buildingType;
    }

    /**
     * Finds the unit that places the action's building, the builder of the site check
     * ({@link org.fogofwarlabs.sc4j.engine.production.PlacementRules#checkSite}).
     *
     * @param issuer the issuer with the local player and the selection
     * @return the first selected unit of the local player that may construct the type, or {@code null} if there is none
     */
    @Override
    public @Nullable Unit findPlacementBuilder(@NotNull CommandIssuer issuer) {
        return ActorCheckUtils.findActor(issuer, this.check);
    }

    /**
     * Returns the resources the action spends.
     *
     * @return the cost of the building type in the construction system
     */
    @Override
    public @NotNull ResourceCost getCost() {
        return this.construction.getCost(this.buildingType);
    }

    /**
     * Returns the capacity of each kind the action's unit uses.
     *
     * @return the capacity amounts of the building type in the production system
     */
    @Override
    public @NotNull TypeAmounts<CapacityKind> getCapacityCost() {
        return this.production.getCapacityCost(this.buildingType);
    }


    /**
     * Submits the action's commands. A targeted action stays the pending action of the issuer's {@link TargetingMode} while it is issued; if it
     * refuses the target, it keeps waiting for another.
     * <p>
     * Submits one construction command at the target's position for the first selected unit of the local player that may construct the type,
     * queued after its orders or in place of them, if the preview of the build action allows it ({@link PlayerActions#build(ActionRequest, Unit,
     * UnitType, int, int, OrderType, boolean)}).
     *
     * @param issuer the issuer with the local player, the selection and the command sink
     * @param target the target the player pointed at, or {@code null} for an action without a target
     * @param queued whether the commands queue after the units' current orders
     * @return {@code true} if the action took the target, {@code false} if there is no target, no unit may construct the type or the site is refused
     */
    @Override
    public boolean issue(@NotNull CommandIssuer issuer, @Nullable CommandTarget target, boolean queued) {
        Unit worker = ActorCheckUtils.findActor(issuer, this.check);

        if (target == null || worker == null) {
            return false;
        }

        int x = target.getX();
        int y = target.getY();

        if (!this.actions.build(this.commandRequest.getPreview(issuer.requirePlayer()), worker, this.buildingType, x, y, null, queued).isAllowed()) {
            return false;
        }

        issuer.submit(this.commandType, this.commandType.create(this.game, worker, this.buildingType, x, y, queued));

        return true;
    }

    /**
     * Finds why the action cannot run for the issuer's player and selection.
     * <p>
     * Returns the verdict of the first selected unit of the player that may construct the type later, else that of the first selected unit of
     * the player.
     *
     * @param issuer the issuer with the local player and the selection
     * @return the refused verdict, or {@code null} if the action may run
     */
    @Override
    public @Nullable ActionVerdict findRefusal(@NotNull CommandIssuer issuer) {
        return ActorCheckUtils.findRefusal(issuer, this.check);
    }

    /**
     * Checks whether the game's rules let a player construct the type with a unit, without a site.
     *
     * @param player the player
     * @param unit   the unit
     * @return the verdict
     */
    private @NotNull ActionVerdict checkConstruction(@NotNull Player player, @NotNull Unit unit) {
        return this.actions.checkConstruction(this.commandRequest.getPreview(player), unit, this.buildingType);
    }
}
