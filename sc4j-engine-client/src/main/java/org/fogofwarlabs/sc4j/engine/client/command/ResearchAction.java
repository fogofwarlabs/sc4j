package org.fogofwarlabs.sc4j.engine.client.command;

import org.fogofwarlabs.sc4j.engine.action.ActionRequest;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.action.PlayerActions;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.content.definition.PlayerProperties;
import org.fogofwarlabs.sc4j.engine.content.economy.ResourceCost;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.content.type.TechType;
import org.fogofwarlabs.sc4j.engine.content.type.UpgradeType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.production.ResearchSystem;
import org.fogofwarlabs.sc4j.engine.production.ResearchTechCommandType;
import org.fogofwarlabs.sc4j.engine.production.ResearchUpgradeCommandType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Researches a tech or the next level of an upgrade at a selected producer: an action without a target that submits one
 * {@link ResearchTechCommandType} or {@link ResearchUpgradeCommandType} command for the first selected unit of the local player the game's rules
 * let research it now ({@link PlayerActions#checkResearch}, {@link PlayerActions#checkUpgrade}). The action is refused ({@link #findRefusal})
 * while no selected unit may research it, with the verdict of the first selected unit that could research it later, else of the first selected
 * unit of the player.
 */
public final class ResearchAction implements CommandAction {
    /**
     * Creates a {@link ResearchAction} instance of a tech.
     *
     * @param game        the game the selected units belong to
     * @param commandType the tech research command of the mod's command stream
     * @param tech        the tech
     * @return the created {@link ResearchAction} instance
     */
    public static @NotNull ResearchAction ofTech(@NotNull Game game, @NotNull ResearchTechCommandType commandType, @NotNull TechType tech) {
        return new ResearchAction(game, tech, commandType, commandType, tech, null, null, null);
    }

    /**
     * Creates a {@link ResearchAction} instance of the next level of an upgrade of a player.
     *
     * @param game        the game the selected units belong to
     * @param commandType the upgrade research command of the mod's command stream
     * @param upgrade     the upgrade
     * @param player      the player whose next level the action researches and costs
     * @return the created {@link ResearchAction} instance
     */
    public static @NotNull ResearchAction ofUpgrade(@NotNull Game game, @NotNull ResearchUpgradeCommandType commandType,
                                                    @NotNull UpgradeType upgrade, @NotNull Player player) {
        return new ResearchAction(game, upgrade, commandType, null, null, commandType, upgrade, player);
    }


    private final @NotNull Game game;

    private final @NotNull ContentType researchedType;

    private final @Nullable ResearchTechCommandType techCommandType;
    private final @Nullable TechType tech;

    private final @Nullable ResearchUpgradeCommandType upgradeCommandType;
    private final @Nullable UpgradeType upgrade;
    private final @Nullable Player upgradePlayer;

    private final @NotNull PlayerActions actions;
    private final @NotNull ResearchSystem research;

    private final @NotNull CommandRequest commandRequest;
    private final @NotNull ActorCheckUtils.ActorCheck check;

    private ResearchAction(@NotNull Game game,
                           @NotNull ContentType researchedType, @NotNull CommandType<?> commandType,
                           @Nullable ResearchTechCommandType techCommandType, @Nullable TechType tech,
                           @Nullable ResearchUpgradeCommandType upgradeCommandType, @Nullable UpgradeType upgrade, @Nullable Player upgradePlayer) {
        this.game = game;

        this.researchedType = researchedType;

        this.techCommandType = techCommandType;
        this.tech            = tech;

        this.upgradeCommandType = upgradeCommandType;
        this.upgrade            = upgrade;
        this.upgradePlayer      = upgradePlayer;

        this.actions  = game.getPlayerActions();
        this.research = game.getSystem(ResearchSystem.KEY);

        this.commandRequest = new CommandRequest(commandType);
        this.check          = this::checkResearch;
    }

    /**
     * @return the researched tech or upgrade type
     */
    public @NotNull ContentType getResearchedType() {
        return this.researchedType;
    }

    /**
     * @return {@code true} if the action needs a target the player points at, {@code false} if it runs at once: research runs at once
     */
    @Override
    public boolean isTargeted() {
        return false;
    }

    /**
     * Returns the resources the action spends.
     *
     * @return the cost of the tech, or of the upgrade's next level for the action's player, in the game's research system
     */
    @Override
    public @NotNull ResourceCost getCost() {
        TechType researchedTech = this.tech;
        UpgradeType researchedUpgrade = this.upgrade;
        Player player = this.upgradePlayer;

        if (researchedTech != null) {
            return this.research.getCost(researchedTech);
        }

        if (researchedUpgrade == null || player == null) {
            return ResourceCost.NONE;
        }

        int level = this.game.getContent().getPlayerTable(UpgradeType.KIND).get(PlayerProperties.UPGRADE_LEVEL, player, researchedUpgrade);

        return this.research.getCost(researchedUpgrade, level + 1);
    }


    /**
     * Submits the action's commands. A targeted action is still the waiting action of the issuer's {@link TargetingMode} while it is
     * issued; it may refuse the target (for example a place a building cannot stand on), and then it keeps waiting for another.
     * <p>
     * Submits one research command for the first selected unit of the local player that may research it now.
     *
     * @param issuer the issuer: the local player, the selection and the command sink
     * @param target the target the player pointed at, or {@code null} for an action without a target
     * @param queued whether the commands queue after the units' current orders (Shift held)
     * @return {@code true} if the action ran, {@code false} if no selected unit may research it
     */
    @Override
    public boolean issue(@NotNull CommandIssuer issuer, @Nullable CommandTarget target, boolean queued) {
        Unit producer = ActorCheckUtils.findActor(issuer, this.check);

        if (producer == null) {
            return false;
        }

        ResearchTechCommandType techCommand = this.techCommandType;
        TechType researchedTech = this.tech;
        ResearchUpgradeCommandType upgradeCommand = this.upgradeCommandType;
        UpgradeType researchedUpgrade = this.upgrade;

        if (techCommand != null && researchedTech != null) {
            issuer.submit(techCommand, techCommand.create(this.game, producer, researchedTech));
        } else if (upgradeCommand != null && researchedUpgrade != null) {
            issuer.submit(upgradeCommand, upgradeCommand.create(this.game, producer, researchedUpgrade));
        }

        return true;
    }

    /**
     * Finds why the action cannot run now for the issuer's player and selection, for example a missing requirement or resource: the verdict
     * of the game's rules.
     * <p>
     * Without a selected unit that may research it now, the verdict of the first selected unit of the player that could research it later, else
     * of the first selected unit of the player.
     *
     * @param issuer the issuer: the local player and the selection
     * @return the refused verdict, or {@code null} if the action may run
     */
    @Override
    public @Nullable ActionVerdict findRefusal(@NotNull CommandIssuer issuer) {
        return ActorCheckUtils.findRefusal(issuer, this.check);
    }

    /**
     * Checks whether the game's rules let a player research the tech or the upgrade's next level at a unit now.
     *
     * @param player the player
     * @param unit   the unit
     * @return the verdict
     */
    private @NotNull ActionVerdict checkResearch(@NotNull Player player, @NotNull Unit unit) {
        TechType researchedTech = this.tech;
        UpgradeType researchedUpgrade = this.upgrade;
        ActionRequest request = this.commandRequest.getPreview(player);

        if (researchedTech != null) {
            return this.actions.checkResearch(request, unit, researchedTech);
        }

        return researchedUpgrade != null ? this.actions.checkUpgrade(request, unit, researchedUpgrade) : ActionVerdict.UNSUPPORTED;
    }
}
